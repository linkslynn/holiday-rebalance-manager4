package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import com.tiaoxiu.v4.security.JwtUtil;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Service
public class AuthService {
    private final ConfigService cfg;
    private final Db db;
    private final JwtUtil jwt;
    private final BCryptPasswordEncoder enc;
    private final LogService logs;
    private final PermissionService perms;

    public AuthService(Db db, JwtUtil jwt, BCryptPasswordEncoder enc, LogService logs, PermissionService perms, ConfigService cfg) {
        this.db = db;
        this.jwt = jwt;
        this.enc = enc;
        this.logs = logs;
        this.perms = perms;
    
        this.cfg = cfg;
    }

    /**
     * 登录不做整体事务：失败计数与失败日志必须在抛出“密码错误”后仍然落库，
     * 否则 @Transactional 会随异常回滚，导致锁定策略完全失效。
     */
    public Map<String, Object> login(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank())
            throw new BizException("请输入账号与密码");

        Map<String, Object> u = db.one(
                "SELECT * FROM users WHERE username = :u", new MapSqlParameterSource("u", username.trim()));
        if (u == null) {
            logs.session(null, username, null, "LOGIN_FAIL", "账号不存在");
            throw new BizException("账号或密码不正确");
        }
        Long uid = Db.lng(u, "id");
        String status = Db.str(u, "status");
        if ("RESIGNED".equals(status)) {
            logs.session(uid, username, Db.str(u, "name"), "LOGIN_FAIL", "已离职");
            throw new BizException("该账号已离职，无法登录");
        }
        if ("DISABLED".equals(status)) {
            logs.session(uid, username, Db.str(u, "name"), "LOGIN_FAIL", "已禁用");
            throw new BizException("该账号已被禁用，请联系管理员");
        }
        String lockedUntil = Db.str(u, "loginLockedUntil");
        if (lockedUntil != null && LocalDateTime.parse(lockedUntil.replace(' ', 'T')).isAfter(LocalDateTime.now()))
            throw new BizException("登录失败次数过多，账号已临时锁定，请稍后再试");

        if (!enc.matches(password, Db.str(u, "password"))) {
            int fail = (Db.intg(u, "loginFailCount") == null ? 0 : Db.intg(u, "loginFailCount")) + 1;
            MapSqlParameterSource p = new MapSqlParameterSource("id", uid).addValue("f", fail);
            String sql = "UPDATE users SET login_fail_count = :f WHERE id = :id";
            if (fail >= 5) {
                sql = "UPDATE users SET login_fail_count = :f, login_locked_until = :until WHERE id = :id";
                p.addValue("until", LocalDateTime.now().plusMinutes(15));
            }
            db.update(sql, p);
            logs.session(uid, username, Db.str(u, "name"), "LOGIN_FAIL", "口令错误（第 " + fail + " 次）");
            throw new BizException("账号或密码不正确");
        }

        db.update("UPDATE users SET login_fail_count = 0, login_locked_until = NULL WHERE id = :id",
                new MapSqlParameterSource("id", uid));

        List<String> roles = db.list(
                "SELECT r.code FROM user_roles ur JOIN roles r ON r.id = ur.role_id WHERE ur.user_id = :id",
                new MapSqlParameterSource("id", uid)).stream().map(x -> Db.str(x, "code")).toList();

        long tv = Db.lng(u, "tokenVersion") == null ? 0 : Db.lng(u, "tokenVersion");
        String token = jwt.issue(uid, Db.str(u, "username"), Db.str(u, "name"), roles, tv);
        logs.session(uid, username, Db.str(u, "name"), "LOGIN", "成功");

        return Map.of(
                "token", token,
                "user", profile(u, roles),
                "mustChangePwd", Db.intg(u, "mustChangePwd") != null && Db.intg(u, "mustChangePwd") == 1,
                "permissions", perms.ofRoles(roles),
                "roles", roles);
    }

    public Map<String, Object> profile(Map<String, Object> u, List<String> roles) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", Db.lng(u, "id"));
        m.put("username", Db.str(u, "username"));
        m.put("name", Db.str(u, "name"));
        m.put("email", Db.str(u, "email"));
        m.put("phone", Db.str(u, "phone"));
        m.put("department", Db.str(u, "department"));
        m.put("position", Db.str(u, "position"));
        m.put("status", Db.str(u, "status"));
        m.put("builtin", Db.intg(u, "builtin"));
        m.put("hireDate", Db.str(u, "hireDate"));
        m.put("roles", roles);
        m.put("roleLabel", roles.contains("ADMIN") ? "管理员" : roles.contains("CLERK") ? "录入员" : "普通员工");
        return m;
    }

    public Map<String, Object> me() {
        Ctx.User c = Ctx.get();
        Map<String, Object> u = db.one("SELECT * FROM users WHERE id = :id", new MapSqlParameterSource("id", c.id()));
        if (u == null) throw new BizException(401, "账号不存在");
        List<String> roles = new ArrayList<>(c.roles());
        return Map.of(
                "user", profile(u, roles),
                "roles", roles,
                "permissions", perms.ofRoles(roles),
                "mustChangePwd", Db.intg(u, "mustChangePwd") != null && Db.intg(u, "mustChangePwd") == 1);
    }

    public void logout() {
        Ctx.User c = Ctx.get();
        logs.session(c.id(), c.username(), c.name(), "LOGOUT", "成功");
    }

    /** 密码规则：≥8 位、字母+数字、不含账号名（与原型一致）。 */
    public static List<String> pwdErrors(String pwd, String username) {
        return pwdErrors(pwd, username, 8);
    }

    /** 允许调用方传入最小长度（来自系统配置 pwd.min.length）。 */
    public static List<String> pwdErrors(String pwd, String username, int minLen) {
        List<String> errs = new ArrayList<>();
        if (pwd == null || pwd.length() < minLen) errs.add("长度至少 " + minLen + " 位");
        if (pwd == null || !pwd.matches(".*[A-Za-z].*") || !pwd.matches(".*\\d.*")) errs.add("需同时包含字母与数字");
        if (pwd != null && username != null && pwd.toLowerCase().contains(username.toLowerCase())) errs.add("不得与账号相同");
        return errs;
    }

    @Transactional
    public void changePassword(String oldPwd, String newPwd, String confirm) {
        Ctx.User c = Ctx.get();
        if (oldPwd == null || oldPwd.isBlank()) throw new BizException("请输入当前密码");
        Map<String, Object> u = db.one("SELECT * FROM users WHERE id = :id", new MapSqlParameterSource("id", c.id()));
        if (u == null) throw new BizException("账号不存在");
        if (!enc.matches(oldPwd, Db.str(u, "password"))) throw new BizException("当前密码不正确");
        if (!Objects.equals(newPwd, confirm)) throw new BizException("两次输入的新密码不一致");
        List<String> errs = pwdErrors(newPwd, Db.str(u, "username"), (int) cfg.num("pwd.min.length", 8));
        if (!errs.isEmpty()) throw new BizException("新密码不符合规则：" + String.join("、", errs));
        if (enc.matches(newPwd, Db.str(u, "password"))) throw new BizException("新密码不能与当前密码相同");

        db.update("""
            UPDATE users SET password = :p, must_change_pwd = 0, token_version = token_version + 1 WHERE id = :id
            """, new MapSqlParameterSource("p", enc.encode(newPwd)).addValue("id", c.id()));
        logs.audit("个人中心", "UPDATE", "修改密码", null, null);
        logs.session(c.id(), c.username(), c.name(), "CHANGE_PWD", "成功");
    }

    /** 管理员重置他人密码：置为需改密状态。 */
    @Transactional
    public void resetPassword(long userId, String newPwd) {
        List<String> errs = pwdErrors(newPwd, null);
        if (!errs.isEmpty()) throw new BizException("新密码不符合规则：" + String.join("、", errs));
        db.update("""
            UPDATE users SET password = :p, must_change_pwd = 1, token_version = token_version + 1,
                   login_fail_count = 0, login_locked_until = NULL WHERE id = :id
            """, new MapSqlParameterSource("p", enc.encode(newPwd)).addValue("id", userId));
        logs.audit("用户管理", "UPDATE", "重置密码 #" + userId, null, null);
    }
}
