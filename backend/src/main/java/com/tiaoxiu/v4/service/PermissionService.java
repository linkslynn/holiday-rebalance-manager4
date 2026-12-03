package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.Db;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 权限：菜单/按钮/字段三级。
 * 前端拿 permissions 决定"显不显示"，后端拿 can() 决定"能不能做"——两边同源。
 */
@Service
public class PermissionService {
    private final Db db;

    public PermissionService(Db db) { this.db = db; }

    /** code -> {view,create,update,delete,export}；字段权限以 view=false 表示隐藏。 */
    public Map<String, Map<String, Object>> ofRoles(List<String> roles) {
        if (roles == null || roles.isEmpty()) return Map.of();
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        List<Map<String, Object>> rows = db.list("""
            SELECT s.code, MAX(rr.can_view) v, MAX(rr.can_create) c, MAX(rr.can_update) u,
                   MAX(rr.can_delete) d, MAX(rr.can_export) e
            FROM role_resources rr
            JOIN resources s ON s.id = rr.resource_id
            JOIN roles r ON r.id = rr.role_id
            WHERE r.code IN (:roles)
            GROUP BY s.code
            """, new MapSqlParameterSource("roles", roles));
        for (Map<String, Object> r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("view", flag(r, "v"));
            m.put("create", flag(r, "c"));
            m.put("update", flag(r, "u"));
            m.put("delete", flag(r, "d"));
            m.put("export", flag(r, "e"));
            out.put(Db.str(r, "code"), m);
        }
        return out;
    }

    public boolean can(List<String> roles, String code, String action) {
        Map<String, Object> m = ofRoles(roles).get(code);
        return m != null && Boolean.TRUE.equals(m.get(action));
    }

    /**
     * 按「菜单码 + 动作」判定：动作位存放在子资源行（如 ledger-overtime.create）上，
     * 菜单行只有 can_view。因此先查动作资源，查不到再回落到菜单行的 view。
     */
    public boolean canAction(List<String> roles, String code, String action) {
        if (roles == null || roles.isEmpty()) return false;
        Map<String, Map<String, Object>> all = ofRoles(roles);
        Map<String, Object> act = all.get(code + "." + action);
        if (act != null) {
            // 动作资源出现在授权清单里即视为允许：
            // 管理侧写具体动作位（can_create=1），员工侧写"列入清单"（can_view=1）
            return Boolean.TRUE.equals(act.get(action)) || Boolean.TRUE.equals(act.get("view"));
        }
        Map<String, Object> menu = all.get(code);
        if (menu != null) {
            if ("view".equals(action)) return Boolean.TRUE.equals(menu.get("view"));
            return Boolean.TRUE.equals(menu.get(action));
        }
        return false;
    }

    public List<Map<String, Object>> tree() {
        List<Map<String, Object>> all = db.list("""
            SELECT id, code, name, type, parent_id, route, sort FROM resources ORDER BY sort, id
            """);
        List<Map<String, Object>> menus = new ArrayList<>();
        for (Map<String, Object> r : all) {
            if ("MENU".equals(Db.str(r, "type"))) {
                r.put("children", new ArrayList<Map<String, Object>>());
                menus.add(r);
            }
        }
        Map<Long, Map<String, Object>> idx = new HashMap<>();
        for (Map<String, Object> m : menus) idx.put(Db.lng(m, "id"), m);
        for (Map<String, Object> r : all) {
            if ("MENU".equals(Db.str(r, "type"))) continue;
            Map<String, Object> parent = idx.get(Db.lng(r, "parentId"));
            if (parent != null) ((List<Map<String, Object>>) parent.get("children")).add(r);
        }
        return menus;
    }

    public List<Map<String, Object>> roleResources(long roleId) {
        return db.list("""
            SELECT s.id AS resource_id, s.code, s.name, s.type, s.parent_id,
                   rr.can_view, rr.can_create, rr.can_update, rr.can_delete, rr.can_export
            FROM resources s
            LEFT JOIN role_resources rr ON rr.resource_id = s.id AND rr.role_id = :rid
            ORDER BY s.sort, s.id
            """, new MapSqlParameterSource("rid", roleId));
    }

    /** 整体覆盖式保存某角色的授权矩阵。 */
    public void saveRoleResources(long roleId, List<Map<String, Object>> items) {
        db.update("DELETE FROM role_resources WHERE role_id = :rid", new MapSqlParameterSource("rid", roleId));
        for (Map<String, Object> it : items) {
            long resId = Db.lng(it, "resourceId");
            db.update("""
                INSERT INTO role_resources (role_id, resource_id, can_view, can_create, can_update, can_delete, can_export)
                VALUES (:rid, :sid, :v, :c, :u, :d, :e)
                """, new MapSqlParameterSource("rid", roleId).addValue("sid", resId)
                    .addValue("v", b(it, "view")).addValue("c", b(it, "create"))
                    .addValue("u", b(it, "update")).addValue("d", b(it, "delete"))
                    .addValue("e", b(it, "export")));
        }
    }

    private static int b(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v instanceof Boolean bo) return bo ? 1 : 0;
        if (v instanceof Number n) return n.intValue() != 0 ? 1 : 0;
        return 0;
    }

    private static boolean flag(Map<String, Object> r, String k) {
        Object v = r.get(k);
        if (v instanceof Number n) return n.intValue() != 0;
        if (v instanceof Boolean b) return b;
        return false;
    }
}
