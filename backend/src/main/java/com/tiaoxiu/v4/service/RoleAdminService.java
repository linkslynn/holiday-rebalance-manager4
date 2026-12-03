package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** 角色管理：新增/改名/删除 + 角色下的用户分配。 */
@Service
public class RoleAdminService {
    private final Db db;
    private final LogService logs;

    public RoleAdminService(Db db, LogService logs) {
        this.db = db;
        this.logs = logs;
    }

    public List<Map<String, Object>> list() {
        return db.list("""
            SELECT r.id, r.code, r.name, r.description, r.builtin, r.sort,
                   (SELECT COUNT(*) FROM user_roles ur WHERE ur.role_id = r.id) AS userCount,
                   (SELECT COUNT(*) FROM role_resources rr WHERE rr.role_id = r.id) AS permCount
            FROM roles r ORDER BY r.sort, r.id
            """, new MapSqlParameterSource());
    }

    @Transactional
    public Map<String, Object> create(String name, String description) {
        Ctx.requireAdmin();
        String nm = name == null ? "" : name.trim();
        if (nm.isEmpty()) throw new BizException("请填写角色名称");
        if (nm.length() > 30) throw new BizException("角色名称不能超过 30 个字");
        long dup = db.count("SELECT COUNT(*) FROM roles WHERE name = :n", new MapSqlParameterSource("n", nm));
        if (dup > 0) throw new BizException("角色「" + nm + "」已存在");

        String code = "ROLE_" + System.currentTimeMillis();
        Long id = db.insert("""
            INSERT INTO roles (code, name, description, builtin, sort, status)
            VALUES (:code, :name, :desc, 0, 99, 'ACTIVE')
            """, new MapSqlParameterSource("code", code).addValue("name", nm)
                .addValue("desc", description == null ? "" : description.trim()));
        logs.audit("角色管理", "CREATE", nm, null, Map.of("name", nm));
        return Map.of("id", id, "code", code, "name", nm);
    }

    public void rename(long id, String name, String description) {
        Ctx.requireAdmin();
        Map<String, Object> r = db.one("SELECT * FROM roles WHERE id = :id", new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("角色不存在");
        String nm = name == null ? "" : name.trim();
        if (nm.isEmpty()) throw new BizException("请填写角色名称");
        long dup = db.count("SELECT COUNT(*) FROM roles WHERE name = :n AND id <> :id",
                new MapSqlParameterSource("n", nm).addValue("id", id));
        if (dup > 0) throw new BizException("角色「" + nm + "」已存在");
        db.update("UPDATE roles SET name = :n, description = :d WHERE id = :id",
                new MapSqlParameterSource("n", nm)
                        .addValue("d", description == null ? Db.str(r, "description") : description.trim())
                        .addValue("id", id));
        logs.audit("角色管理", "UPDATE", nm, Map.of("name", Db.str(r, "name")), Map.of("name", nm));
    }

    @Transactional
    public void delete(long id) {
        Ctx.requireAdmin();
        Map<String, Object> r = db.one("SELECT * FROM roles WHERE id = :id", new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("角色不存在");
        if (Db.intg(r, "builtin") != null && Db.intg(r, "builtin") == 1)
            throw new BizException("内置角色不可删除");
        long users = db.count("SELECT COUNT(*) FROM user_roles WHERE role_id = :id",
                new MapSqlParameterSource("id", id));
        if (users > 0) throw new BizException("该角色下还有 " + users + " 名用户，请先移出后再删除");
        db.update("DELETE FROM role_resources WHERE role_id = :id", new MapSqlParameterSource("id", id));
        db.update("DELETE FROM roles WHERE id = :id", new MapSqlParameterSource("id", id));
        logs.audit("角色管理", "DELETE", Db.str(r, "name"), Map.of("name", Db.str(r, "name")), null);
    }

    /** 角色下的用户（支持关键字搜索）。 */
    public Map<String, Object> users(long roleId, String keyword, int page, int size) {
        StringBuilder w = new StringBuilder(" WHERE ur.role_id = :rid ");
        Map<String, Object> p = new HashMap<>();
        p.put("rid", roleId);
        if (keyword != null && !keyword.isBlank()) {
            w.append(" AND (u.name LIKE :kw OR u.username LIKE :kw) ");
            p.put("kw", "%" + keyword.trim() + "%");
        }
        String base = " FROM user_roles ur JOIN users u ON u.id = ur.user_id " + w;
        var data = db.page("SELECT COUNT(*) " + base,
                "SELECT u.id, u.username, u.name, u.department, u.position, u.status " + base
                        + " ORDER BY u.id",
                new MapSqlParameterSource(p), page, size);
        return Map.of("total", data.total(), "page", page, "size", size, "rows", data.rows());
    }

    @Transactional
    public Map<String, Object> assignUsers(long roleId, List<Long> userIds) {
        Ctx.requireAdmin();
        Map<String, Object> r = db.one("SELECT * FROM roles WHERE id = :id", new MapSqlParameterSource("id", roleId));
        if (r == null) throw new BizException("角色不存在");
        int added = 0;
        for (Long uid : userIds == null ? List.<Long>of() : userIds) {
            long exists = db.count("SELECT COUNT(*) FROM user_roles WHERE role_id = :r AND user_id = :u",
                    new MapSqlParameterSource("r", roleId).addValue("u", uid));
            if (exists == 0) {
                db.update("INSERT INTO user_roles (role_id, user_id) VALUES (:r, :u)",
                        new MapSqlParameterSource("r", roleId).addValue("u", uid));
                added++;
            }
        }
        logs.audit("角色管理", "UPDATE", Db.str(r, "name"), null, Map.of("分配用户", added));
        return Map.of("added", added);
    }

    @Transactional
    public void removeUser(long roleId, long userId) {
        Ctx.requireAdmin();
        Map<String, Object> r = db.one("SELECT * FROM roles WHERE id = :id", new MapSqlParameterSource("id", roleId));
        if (r == null) throw new BizException("角色不存在");

        // 管理员角色：至少要留一名管理员，避免系统无人可管
        if ("ADMIN".equals(Db.str(r, "code"))) {
            long left = db.count("""
                SELECT COUNT(*) FROM user_roles ur JOIN roles ro ON ro.id = ur.role_id
                WHERE ro.code = 'ADMIN' AND ur.user_id <> :u
                """, new MapSqlParameterSource("u", userId));
            if (left == 0) throw new BizException("至少保留一名管理员，不能移出最后一位");
        }

        db.update("DELETE FROM user_roles WHERE role_id = :r AND user_id = :u",
                new MapSqlParameterSource("r", roleId).addValue("u", userId));

        // 移出后若已无任何角色，自动回落到「普通员工」，避免出现无权限账号
        long remain = db.count("SELECT COUNT(*) FROM user_roles WHERE user_id = :u",
                new MapSqlParameterSource("u", userId));
        if (remain == 0) {
            Map<String, Object> emp = db.one("SELECT id FROM roles WHERE code = 'EMPLOYEE'",
                    new MapSqlParameterSource());
            if (emp != null) {
                db.update("INSERT INTO user_roles (role_id, user_id) VALUES (:r, :u)",
                        new MapSqlParameterSource("r", Db.lng(emp, "id")).addValue("u", userId));
            }
        }
        logs.audit("角色管理", "UPDATE", Db.str(r, "name"), null,
                Map.of("移出用户", userId, "回落普通员工", remain == 0));
    }

    /** 全部用户（分配弹窗左侧候选，带"已在该角色"标记）。 */
    public List<Map<String, Object>> candidates(long roleId, String keyword) {
        StringBuilder w = new StringBuilder(" WHERE u.status = 'ACTIVE' ");
        Map<String, Object> p = new HashMap<>();
        p.put("rid", roleId);
        if (keyword != null && !keyword.isBlank()) {
            w.append(" AND (u.name LIKE :kw OR u.username LIKE :kw) ");
            p.put("kw", "%" + keyword.trim() + "%");
        }
        return db.list("""
            SELECT u.id, u.username, u.name, u.department, u.position,
                   EXISTS(SELECT 1 FROM user_roles ur WHERE ur.user_id = u.id AND ur.role_id = :rid) AS joined
            FROM users u
            """ + w + " ORDER BY u.id LIMIT 500", new MapSqlParameterSource(p));
    }
}
