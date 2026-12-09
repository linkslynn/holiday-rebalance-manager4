package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import com.tiaoxiu.v4.common.PageData;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class UserAdminService {
    private final ConfigService cfg;
    private final Db db;
    private final LogService logs;
    private final AuthService auth;
    private final BCryptPasswordEncoder enc;

    public UserAdminService(Db db, LogService logs, AuthService auth, BCryptPasswordEncoder enc, ConfigService cfg) {
        this.db = db;
        this.logs = logs;
        this.auth = auth;
        this.enc = enc;
    
        this.cfg = cfg;
    }

    public PageData<Map<String, Object>> list(Map<String, Object> f, int page, int size) {
        StringBuilder w = new StringBuilder(" WHERE u.builtin = 0 ");
        Map<String, Object> p = new HashMap<>();
        String kw = f.get("keyword") == null ? null : String.valueOf(f.get("keyword"));
        if (kw != null && !kw.isBlank()) {
            w.append(" AND (u.name LIKE :kw OR u.username LIKE :kw OR u.email LIKE :kw) ");
            p.put("kw", "%" + kw.trim() + "%");
        }
        if (f.get("dept") != null && !String.valueOf(f.get("dept")).isBlank()) {
            w.append(" AND u.department = :dept "); p.put("dept", f.get("dept"));
        }
        if (f.get("position") != null && !String.valueOf(f.get("position")).isBlank()) {
            w.append(" AND u.position = :pos "); p.put("pos", f.get("position"));
        }
        String st = f.get("status") == null ? null : String.valueOf(f.get("status"));
        if (st != null && !st.isBlank() && !"ALL".equals(st)) { w.append(" AND u.status = :st "); p.put("st", st); }

        String base = " FROM users u " + w;
        PageData<Map<String, Object>> pd = db.page("SELECT COUNT(*) " + base,
                """
                SELECT u.id, u.username, u.name, u.email, u.phone, u.department, u.position, u.status,
                       u.hire_date, u.builtin, u.must_change_pwd, u.created_at,
                       (SELECT GROUP_CONCAT(r.code) FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                         WHERE ur.user_id = u.id) AS role_codes
                """ + base + " ORDER BY u.id", new MapSqlParameterSource(p), page, size);
        for (Map<String, Object> r : pd.rows()) {
            String codes = Db.str(r, "roleCodes");
            r.put("roles", codes == null ? List.of() : Arrays.asList(codes.split(",")));
        }
        return pd;
    }

    public Map<String, Object> detail(long id) {
        Map<String, Object> r = db.one("SELECT * FROM users WHERE id = :id", new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("用户不存在");
        r.remove("password");
        r.put("roles", db.list("SELECT r.code FROM user_roles ur JOIN roles r ON r.id = ur.role_id WHERE ur.user_id = :id",
                new MapSqlParameterSource("id", id)).stream().map(x -> Db.str(x, "code")).toList());
        return r;
    }

    @Transactional
    public Map<String, Object> create(Map<String, Object> req) {
        Ctx.requireAdmin();
        String username = trim(req.get("username"));
        String name = trim(req.get("name"));
        String email = trim(req.get("email"));
        if (username == null) throw new BizException("请填写账号");
        if (!username.matches("^[A-Za-z0-9_]{3,32}$"))
            throw new BizException("账号只能包含字母、数字、下划线，长度 3-32 位");
        if (name == null) throw new BizException("请填写姓名");
        if (email != null && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw new BizException("邮箱格式不正确");
        if (db.count("SELECT COUNT(*) FROM users WHERE username = :u", new MapSqlParameterSource("u", username)) > 0)
            throw new BizException("账号已存在");

        String role = trim(req.get("role"));
        if (role == null) role = "EMPLOYEE";
        // 角色变更限制：新建时只允许普通员工/录入员，管理员角色不通过界面授予
        if (!List.of("EMPLOYEE", "CLERK").contains(role)) throw new BizException("仅可创建普通员工或录入员");

        String pwd = trim(req.get("password"));
        if (pwd == null) pwd = "Tiaoxiu@" + new Random().nextInt(9000, 9999);
        List<String> errs = AuthService.pwdErrors(pwd, username, (int) cfg.num("pwd.min.length", 8));
        if (!errs.isEmpty()) throw new BizException("初始密码不符合规则：" + String.join("、", errs));

        long id = db.insert("""
            INSERT INTO users (username, password, name, email, phone, department, position, hire_date,
                               status, must_change_pwd, builtin)
            VALUES (:un, :pw, :nm, :em, :ph, :dp, :ps, :hd, 'ACTIVE', 1, 0)
            """, new MapSqlParameterSource("un", username).addValue("pw", enc.encode(pwd))
                .addValue("nm", name).addValue("em", email).addValue("ph", trim(req.get("phone")))
                .addValue("dp", trim(req.get("department"))).addValue("ps", trim(req.get("position")))
                .addValue("hd", trim(req.get("hireDate"))));

        Long roleId = db.lng(db.one("SELECT id FROM roles WHERE code = :c", new MapSqlParameterSource("c", role)), "id");
        db.update("INSERT INTO user_roles (user_id, role_id) VALUES (:u, :r)",
                new MapSqlParameterSource("u", id).addValue("r", roleId));
        ensureDict(trim(req.get("department")), trim(req.get("position")));
        logs.audit("用户管理", "CREATE", username, null, Map.of("name", name, "role", role));
        Map<String, Object> out = detail(id);
        out.put("initialPassword", pwd);
        return out;
    }

    @Transactional
    public Map<String, Object> update(long id, Map<String, Object> req) {
        Ctx.requireAdmin();
        Map<String, Object> u = db.one("SELECT * FROM users WHERE id = :id", new MapSqlParameterSource("id", id));
        if (u == null) throw new BizException("用户不存在");
        Map<String, Object> before = new LinkedHashMap<>(u);
        before.remove("password");

        String email = trim(req.get("email"));
        if (email != null && !email.isBlank() && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
            throw new BizException("邮箱格式不正确");

        String newUsername = trim(req.get("username"));
        if (newUsername != null && !newUsername.isBlank() && !newUsername.equals(Db.str(u, "username"))) {
            if (!newUsername.matches("^[a-zA-Z0-9_]{3,32}$"))
                throw new BizException("账号只能包含字母、数字、下划线，长度 3-32 位");
            long dup = db.count("SELECT COUNT(*) FROM users WHERE username = :u AND id <> :id",
                    new MapSqlParameterSource("u", newUsername).addValue("id", id));
            if (dup > 0) throw new BizException("账号 " + newUsername + " 已被占用");
        } else {
            newUsername = Db.str(u, "username");
        }

        boolean builtin = Db.intg(u, "builtin") != null && Db.intg(u, "builtin") == 1;
        if (builtin) {
            // 内置管理员仅允许改邮箱
            db.update("UPDATE users SET email = :em WHERE id = :id",
                    new MapSqlParameterSource("em", email).addValue("id", id));
            logs.audit("用户管理", "UPDATE", Db.str(u, "username"), before, Map.of("email", email));
            return detail(id);
        }

        db.update("""
            UPDATE users SET username = :un, name = :nm, email = :em, phone = :ph, department = :dp, position = :ps,
                   hire_date = :hd, token_version = token_version + 1
            WHERE id = :id
            """, new MapSqlParameterSource("un", newUsername).addValue("nm", coalesce(trim(req.get("name")), Db.str(u, "name")))
                .addValue("em", email).addValue("ph", trim(req.get("phone")))
                .addValue("dp", trim(req.get("department"))).addValue("ps", trim(req.get("position")))
                .addValue("hd", trim(req.get("hireDate"))).addValue("id", id));

        String role = trim(req.get("role"));
        if (role != null) {
            List<String> cur = db.list("SELECT r.code FROM user_roles ur JOIN roles r ON r.id = ur.role_id WHERE ur.user_id = :id",
                    new MapSqlParameterSource("id", id)).stream().map(x -> Db.str(x, "code")).toList();
            if (!cur.contains(role)) {
                if (List.of("ADMIN", "CLERK").contains(role) && !cur.contains("CLERK"))
                    throw new BizException("不允许将普通员工变更为录入员或系统管理员，角色须与创建时一致");
                if (cur.contains("ADMIN")) throw new BizException("管理员角色不可在此变更");
                db.update("DELETE FROM user_roles WHERE user_id = :id", new MapSqlParameterSource("id", id));
                Long rid = db.lng(db.one("SELECT id FROM roles WHERE code = :c", new MapSqlParameterSource("c", role)), "id");
                db.update("INSERT INTO user_roles (user_id, role_id) VALUES (:u, :r)",
                        new MapSqlParameterSource("u", id).addValue("r", rid));
            }
        }
        ensureDict(trim(req.get("department")), trim(req.get("position")));
        logs.audit("用户管理", "UPDATE", Db.str(u, "username"), before, detail(id));
        return detail(id);
    }

    @Transactional
    public void setStatus(long id, String status, String reason) {
        Ctx.requireAdmin();
        if (!List.of("ACTIVE", "DISABLED", "RESIGNED").contains(status)) throw new BizException("状态不合法");
        Map<String, Object> u = db.one("SELECT * FROM users WHERE id = :id", new MapSqlParameterSource("id", id));
        if (u == null) throw new BizException("用户不存在");
        if (Db.intg(u, "builtin") != null && Db.intg(u, "builtin") == 1) throw new BizException("内置管理员不可停用");

        if ("RESIGNED".equals(status)) {
            db.update("""
                UPDATE users SET status = 'RESIGNED', resigned_at = NOW(), balance_frozen = 1,
                       token_version = token_version + 1 WHERE id = :id
                """, new MapSqlParameterSource("id", id));
        } else {
            if ("ACTIVE".equals(status)) {
                db.update("""
                    UPDATE users SET status = 'ACTIVE', resigned_at = NULL, balance_frozen = 0,
                           token_version = token_version + 1 WHERE id = :id
                    """, new MapSqlParameterSource("id", id));
                logs.audit("用户管理", "UPDATE", Db.str(u, "username"), null,
                        java.util.Map.of("action", "撤销离职/解禁", "reason", reason == null ? "" : reason));
                return;
            }
            db.update("""
                UPDATE users SET status = :st, token_version = token_version + 1,
                       balance_frozen = CASE WHEN :st = 'ACTIVE' THEN 0 ELSE balance_frozen END
                WHERE id = :id
                """, new MapSqlParameterSource("st", status).addValue("id", id));
        }
        logs.audit("用户管理", "UPDATE", Db.str(u, "username"), Map.of("status", Db.str(u, "status")),
                Map.of("status", status, "reason", reason == null ? "" : reason));
    }

    @Transactional
    public void resign(long id, String dateStr) {
        setStatus(id, "RESIGNED", "离职处理 " + (dateStr == null ? "" : dateStr));
    }

    public Map<String, Object> options() {
        // 只展示在职员工实际使用的部门/岗位，避免字典里的历史值干扰筛选
        List<String> depts = db.list("""
            SELECT DISTINCT u.department AS name FROM users u
            JOIN user_roles ur ON ur.user_id = u.id
            JOIN roles r ON r.id = ur.role_id AND r.code = 'EMPLOYEE'
            WHERE u.status = 'ACTIVE' AND u.department IS NOT NULL AND u.department <> ''
            ORDER BY u.department
            """, null).stream().map(x -> Db.str(x, "name")).toList();
        List<String> positions = db.list("""
            SELECT DISTINCT u.position AS name FROM users u
            JOIN user_roles ur ON ur.user_id = u.id
            JOIN roles r ON r.id = ur.role_id AND r.code = 'EMPLOYEE'
            WHERE u.status = 'ACTIVE' AND u.position IS NOT NULL AND u.position <> ''
            ORDER BY u.position
            """, null).stream().map(x -> Db.str(x, "name")).toList();
        List<Map<String, Object>> staff = db.list("""
            SELECT u.id, u.name, u.username, u.department, u.position
            FROM users u JOIN user_roles ur ON ur.user_id = u.id
            JOIN roles r ON r.id = ur.role_id AND r.code = 'EMPLOYEE'
            WHERE u.status = 'ACTIVE' ORDER BY u.name
            """, null);
        return Map.of("departments", depts, "positions", positions, "staff", staff);
    }

    public void addDict(String kind, String name) {
        Ctx.requireManager();
        if (name == null || name.isBlank()) throw new BizException("名称不能为空");
        String table = "dept".equals(kind) ? "departments" : "positions";
        db.update("INSERT IGNORE INTO " + table + " (name) VALUES (:n)", new MapSqlParameterSource("n", name.trim()));
    }

    private void ensureDict(String dept, String pos) {
        if (dept != null && !dept.isBlank())
            db.update("INSERT IGNORE INTO departments (name) VALUES (:n)", new MapSqlParameterSource("n", dept));
        if (pos != null && !pos.isBlank())
            db.update("INSERT IGNORE INTO positions (name) VALUES (:n)", new MapSqlParameterSource("n", pos));
    }

    private static String trim(Object o) { return o == null ? null : String.valueOf(o).trim(); }

    private static String coalesce(String a, String b) { return a == null || a.isBlank() ? b : a; }
}
