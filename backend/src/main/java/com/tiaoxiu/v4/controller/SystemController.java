package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.ConfigService;
import com.tiaoxiu.v4.service.LogService;
import com.tiaoxiu.v4.service.PermissionService;
import com.tiaoxiu.v4.service.RoleAdminService;
import com.tiaoxiu.v4.service.BackupService;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class SystemController {
    private final Db db;
    private final ConfigService cfg;
    private final PermissionService perms;
    private final LogService logs;
    private final RoleAdminService roleAdmin;
    private final BackupService backup;

    public SystemController(Db db, ConfigService cfg, PermissionService perms, LogService logs, RoleAdminService roleAdmin, BackupService backup) {
        this.db = db;
        this.cfg = cfg;
        this.perms = perms;
        this.logs = logs;
        this.roleAdmin = roleAdmin;
        this.backup = backup;
    }

    // ---------- 配置 ----------
    @GetMapping("/configs")
    public R configs() {
        Ctx.requireAdmin();
        return R.ok(cfg.all());
    }

    @PutMapping("/configs/{key}")
    public R updateConfig(@PathVariable String key, @RequestBody Map<String, String> b) {
        Ctx.requireAdmin();
        String before = cfg.get(key, null);
        String after = cfg.update(key, b.get("value"), Ctx.get().id());
        logs.audit("系统配置", "UPDATE", key,
                before == null ? null : Map.of("value", before),
                Map.of("value", after));
        return R.ok();
    }

    // ---------- 权限 ----------
    @GetMapping("/permissions/tree")
    public R tree() {
        Ctx.requireAdmin();
        return R.ok(perms.tree());
    }

    @GetMapping("/roles")
    public R roles() {
        Ctx.requireAdmin();
        return R.ok(roleAdmin.list());
    }

    @PostMapping("/roles")
    public R createRole(@RequestBody Map<String, Object> b) {
        return R.ok(roleAdmin.create(str(b.get("name")), str(b.get("description"))));
    }

    @PutMapping("/roles/{id}")
    public R renameRole(@PathVariable long id, @RequestBody Map<String, Object> b) {
        roleAdmin.rename(id, str(b.get("name")), str(b.get("description")));
        return R.ok();
    }

    @DeleteMapping("/roles/{id}")
    public R deleteRole(@PathVariable long id) {
        roleAdmin.delete(id);
        return R.ok();
    }

    @GetMapping("/roles/{id}/users")
    public R roleUsers(@PathVariable long id,
                       @RequestParam(required = false) String keyword,
                       @RequestParam(defaultValue = "1") int page,
                       @RequestParam(defaultValue = "20") int size) {
        Ctx.requireAdmin();
        return R.ok(roleAdmin.users(id, keyword, page, size));
    }

    @GetMapping("/roles/{id}/candidates")
    public R roleCandidates(@PathVariable long id, @RequestParam(required = false) String keyword) {
        Ctx.requireAdmin();
        return R.ok(roleAdmin.candidates(id, keyword));
    }

    @PostMapping("/roles/{id}/users")
    public R assignUsers(@PathVariable long id, @RequestBody Map<String, Object> b) {
        @SuppressWarnings("unchecked")
        List<Object> raw = (List<Object>) b.get("userIds");
        List<Long> ids = new ArrayList<>();
        if (raw != null) for (Object o : raw) ids.add(Long.parseLong(String.valueOf(o)));
        return R.ok(roleAdmin.assignUsers(id, ids));
    }

    @DeleteMapping("/roles/{id}/users/{userId}")
    public R removeUser(@PathVariable long id, @PathVariable long userId) {
        roleAdmin.removeUser(id, userId);
        return R.ok();
    }

    @GetMapping("/roles/{id}/resources")
    public R roleResources(@PathVariable long id) {
        Ctx.requireAdmin();
        return R.ok(perms.roleResources(id));
    }

    @PutMapping("/roles/{id}/resources")
    public R saveRoleResources(@PathVariable long id, @RequestBody Map<String, Object> b) {
        Ctx.requireAdmin();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) b.get("items");
        if (items != null) perms.saveRoleResources(id, items);
        logs.audit("角色与权限", "UPDATE", "角色 #" + id, null, Map.of("count", items == null ? 0 : items.size()));
        return R.ok();
    }

    private static String str(Object o) { return o == null ? null : String.valueOf(o); }

    // ---------- 备份 ----------

    @GetMapping("/admin/backup/info")
    public R backupInfo() {
        Ctx.requireAdmin();
        return R.ok(Map.of("info", backup.info()));
    }

    @PostMapping("/admin/backup/run")
    public R backupNow() throws Exception {
        Ctx.requireAdmin();
        var f = backup.runOnce();
        logs.audit("系统备份", "CREATE", f.getName(), null, Map.of("size", f.length()));
        return R.ok(Map.of("file", f.getName(), "size", f.length()));
    }

    // ---------- 日志 ----------
    @GetMapping("/logs/audit")
    public R audit(@RequestParam(defaultValue = "1") int page,
                   @RequestParam(defaultValue = "20") int size,
                   @RequestParam(required = false) String keyword,
                   @RequestParam(required = false) String module,
                   @RequestParam(required = false) String action,
                   @RequestParam(required = false) String from,
                   @RequestParam(required = false) String to) {
        Ctx.requireManager();
        StringBuilder w = new StringBuilder(" WHERE 1=1 ");
        Map<String, Object> p = new java.util.HashMap<>();
        if (keyword != null && !keyword.isBlank()) {
            w.append(" AND (user_name LIKE :kw OR target LIKE :kw OR module LIKE :kw) ");
            p.put("kw", "%" + keyword.trim() + "%");
        }
        if (module != null && !module.isBlank()) { w.append(" AND module = :m "); p.put("m", module); }
        if (action != null && !action.isBlank()) { w.append(" AND action = :a "); p.put("a", action); }
        if (from != null && !from.isBlank()) { w.append(" AND created_at >= :from "); p.put("from", from + " 00:00:00"); }
        if (to != null && !to.isBlank()) { w.append(" AND created_at <= :to "); p.put("to", to + " 23:59:59"); }
        return R.ok(db.page("SELECT COUNT(*) FROM audit_logs" + w,
                "SELECT id, user_name, module, action, target, before_json, after_json, ip, created_at FROM audit_logs"
                        + w + " ORDER BY created_at DESC, id DESC",
                new MapSqlParameterSource(p), page, size));
    }

    @GetMapping("/logs/system")
    public R syslog(@RequestParam(defaultValue = "1") int page,
                    @RequestParam(defaultValue = "20") int size,
                    @RequestParam(required = false) String keyword,
                    @RequestParam(required = false) String event,
                    @RequestParam(required = false) String from,
                    @RequestParam(required = false) String to) {
        Ctx.requireManager();
        StringBuilder w = new StringBuilder(" WHERE 1=1 ");
        Map<String, Object> p = new java.util.HashMap<>();
        if (keyword != null && !keyword.isBlank()) {
            w.append(" AND (username LIKE :kw OR name LIKE :kw OR ip LIKE :kw) ");
            p.put("kw", "%" + keyword.trim() + "%");
        }
        if (event != null && !event.isBlank()) { w.append(" AND event = :e "); p.put("e", event); }
        if (from != null && !from.isBlank()) { w.append(" AND created_at >= :from "); p.put("from", from + " 00:00:00"); }
        if (to != null && !to.isBlank()) { w.append(" AND created_at <= :to "); p.put("to", to + " 23:59:59"); }
        return R.ok(db.page("SELECT COUNT(*) FROM system_logs" + w,
                "SELECT id, username, name, event, ip, user_agent, result, created_at FROM system_logs"
                        + w + " ORDER BY created_at DESC, id DESC",
                new MapSqlParameterSource(p), page, size));
    }

    @GetMapping("/logs/audit/modules")
    public R modules() {
        Ctx.requireManager();
        return R.ok(db.list("SELECT DISTINCT module FROM audit_logs WHERE module IS NOT NULL ORDER BY module"));
    }
}
