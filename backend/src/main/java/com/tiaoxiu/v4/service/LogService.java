package com.tiaoxiu.v4.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

/** 审计日志（谁改了什么）+ 系统日志（谁进谁出）。 */
@Service
public class LogService {
    private static final Logger log = LoggerFactory.getLogger(LogService.class);

    private final Db db;
    private final ObjectMapper om = new ObjectMapper();

    public LogService(Db db) { this.db = db; }

    public void audit(String module, String action, String target, Object before, Object after) {
        Ctx.User u = Ctx.getOrNull();
        try {
            db.update("""
                INSERT INTO audit_logs (user_id, user_name, module, action, target, before_json, after_json, ip)
                VALUES (:uid, :uname, :module, :action, :target, :before, :after, :ip)
                """, new MapSqlParameterSource()
                    .addValue("uid", u == null ? null : u.id())
                    .addValue("uname", u == null ? "系统" : u.name())
                    .addValue("module", module)
                    .addValue("action", action)
                    .addValue("target", target)
                    .addValue("before", toJson(before))
                    .addValue("after", toJson(after))
                    .addValue("ip", ip()));
        } catch (Exception e) {
            log.warn("写审计日志失败: {}", e.getMessage());
        }
    }

    public void session(Long userId, String username, String name, String event, String result) {
        try {
            db.update("""
                INSERT INTO system_logs (user_id, username, name, event, ip, user_agent, result)
                VALUES (:uid, :un, :nm, :ev, :ip, :ua, :rs)
                """, new MapSqlParameterSource()
                    .addValue("uid", userId)
                    .addValue("un", username)
                    .addValue("nm", name)
                    .addValue("ev", event)
                    .addValue("ip", ip())
                    .addValue("ua", ua())
                    .addValue("rs", result));
        } catch (Exception e) {
            log.warn("写系统日志失败: {}", e.getMessage());
        }
    }

    private String toJson(Object o) {
        if (o == null) return null;
        if (o instanceof String s) return s;
        try { return om.writeValueAsString(o); } catch (Exception e) { return String.valueOf(o); }
    }

    public static String ip() {
        HttpServletRequest req = req();
        if (req == null) return null;
        String xf = req.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isBlank()) return xf.split(",")[0].trim();
        return req.getRemoteAddr();
    }

    private static String ua() {
        HttpServletRequest req = req();
        if (req == null) return null;
        String s = req.getHeader("User-Agent");
        return s == null ? null : s.substring(0, Math.min(s.length(), 290));
    }

    private static HttpServletRequest req() {
        var attrs = RequestContextHolder.getRequestAttributes();
        return attrs instanceof ServletRequestAttributes sra ? sra.getRequest() : null;
    }
}
