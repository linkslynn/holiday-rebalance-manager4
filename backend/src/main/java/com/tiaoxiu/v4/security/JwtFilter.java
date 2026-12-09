package com.tiaoxiu.v4.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import com.tiaoxiu.v4.common.R;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class JwtFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(JwtFilter.class);

    private final JwtUtil jwt;
    private final Db db;
    private final ObjectMapper om = new ObjectMapper();

    public JwtFilter(JwtUtil jwt, Db db) {
        this.jwt = jwt;
        this.db = db;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        if ("OPTIONS".equalsIgnoreCase(req.getMethod())) return true;   // CORS 预检不带令牌
        String uri = req.getRequestURI();
        return !uri.startsWith("/api")
                || uri.startsWith("/api/auth/login")
                || uri.startsWith("/api/health");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String auth = req.getHeader("Authorization");
        // 附件预览走 <img>/<iframe>，浏览器不会带自定义头，允许用 token 查询参数兜底（仅 GET 附件）
        if (auth == null && "GET".equalsIgnoreCase(req.getMethod()) && req.getRequestURI().startsWith("/api/attachments/")) {
            String q = req.getParameter("token");
            if (q != null && !q.isBlank()) auth = "Bearer " + q;
        }
        if (auth == null || !auth.startsWith("Bearer ")) {
            // 公告正文图片：<img> 标签无法带 Authorization，且公告本身全员可见，允许匿名读取
            if (auth == null && "GET".equalsIgnoreCase(req.getMethod()) && isAnnouncementImage(req.getRequestURI())) {
                chain.doFilter(req, res);
                return;
            }
            deny(res, "未登录或登录已过期");
            return;
        }
        try {
            Claims c = jwt.parse(auth.substring(7));
            long uid = Long.parseLong(c.getSubject());
            long tv = ((Number) c.get("tv")).longValue();
            Map<String, Object> u = db.one(
                    "SELECT id, username, name, email, department, position, status, token_version FROM users WHERE id = :id",
                    new MapSqlParameterSource("id", uid));
            if (u == null) { deny(res, "账号不存在"); return; }
            if (!"ACTIVE".equals(Db.str(u, "status"))) {
                deny(res, "账号已" + ("RESIGNED".equals(Db.str(u, "status")) ? "离职" : "禁用") + "，无法登录");
                return;
            }
            if (Db.lng(u, "tokenVersion") == null || Db.lng(u, "tokenVersion") != tv) {
                deny(res, "登录状态已失效，请重新登录");
                return;
            }
            List<String> roleList = db.list(
                    "SELECT r.code FROM user_roles ur JOIN roles r ON r.id = ur.role_id WHERE ur.user_id = :id",
                    new MapSqlParameterSource("id", uid))
                    .stream().map(x -> Db.str(x, "code")).toList();
            Set<String> roles = new HashSet<>(roleList);
            Ctx.set(new Ctx.User(uid, Db.str(u, "username"), Db.str(u, "name"), Db.str(u, "email"),
                    Db.str(u, "department"), Db.str(u, "position"), roles));
            // 滑动续期：剩余不足约 2 小时则换发新令牌，前端收到后自动替换
            if (jwt.shouldRenew(c)) {
                String fresh = jwt.issue(uid, Db.str(u, "username"), Db.str(u, "name"), roleList, tv);
                res.setHeader("X-Refresh-Token", fresh);
                res.setHeader("Access-Control-Expose-Headers", "X-Refresh-Token");
            }
            chain.doFilter(req, res);
        } catch (Exception e) {
            log.debug("鉴权失败: {}", e.getMessage());
            deny(res, "登录状态已失效，请重新登录");
        } finally {
            Ctx.clear();
        }
    }

    private void deny(HttpServletResponse res, String msg) throws IOException {
        res.setStatus(401);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write(om.writeValueAsString(R.fail(401, msg)));
    }

    /** 判断请求的是不是公告正文图片（匿名可读）。 */
    private boolean isAnnouncementImage(String uri) {
        try {
            String tail = uri.substring(uri.lastIndexOf('/') + 1);
            if (!tail.matches("\\d+")) return false;
            Map<String, Object> r = db.one(
                "SELECT biz_type AS bizType, mime FROM attachments WHERE id = :id",
                new MapSqlParameterSource("id", Long.parseLong(tail)));
            if (r == null) return false;
            String biz = Db.str(r, "bizType");
            if (biz == null) biz = Db.str(r, "biz_type");
            String mime = Db.str(r, "mime");
            return "ANNOUNCEMENT".equals(biz) && mime != null && mime.startsWith("image/");
        } catch (Exception e) { return false; }
    }
}
