package com.tiaoxiu.v4.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import com.tiaoxiu.v4.common.HtmlSanitizer;
import com.tiaoxiu.v4.common.PageData;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class AnnouncementService {
    private final Db db;
    private final ObjectMapper om = new ObjectMapper();

    public AnnouncementService(Db db) { this.db = db; }

    @Transactional
    public Map<String, Object> create(String title, String bodyHtml, String scopeType, List<String> scope) {
        Ctx.requireAdmin();
        if (title == null || title.isBlank()) throw new BizException("请填写公告标题");
        if (bodyHtml == null || bodyHtml.isBlank()) throw new BizException("请填写公告正文");
        bodyHtml = HtmlSanitizer.clean(bodyHtml);   // 白名单过滤，防存储型 XSS
        if (!List.of("ALL", "ROLE", "POSITION", "USER").contains(scopeType)) throw new BizException("通知范围不正确");
        if (!"ALL".equals(scopeType) && (scope == null || scope.isEmpty()))
            throw new BizException("请选择通知对象");
        String json;
        try { json = scope == null ? null : om.writeValueAsString(scope); }
        catch (Exception e) { throw new BizException("通知对象格式不正确"); }

        long id = db.insert("""
            INSERT INTO announcements (title, body_html, scope_type, scope_json, sender_id)
            VALUES (:t, :b, :st, :sj, :sid)
            """, new MapSqlParameterSource("t", title).addValue("b", bodyHtml)
                .addValue("st", scopeType).addValue("sj", json).addValue("sid", Ctx.get().id()));
        // 定向公告同时落一条个人消息，保证"消息"页能收到
        return detail(id);
    }

    public PageData<Map<String, Object>> list(int page, int size) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        StringBuilder w = new StringBuilder(" WHERE 1=1 ");
        if (!Ctx.get().isManagerSide()) {
            // 员工只看：全体公告 + 与自己角色/岗位/账号相关的定向公告
            StringBuilder vis = new StringBuilder(" AND (a.scope_type = 'ALL'");
            int i = 0;
            for (String role : Ctx.get().roles()) {
                vis.append(" OR (a.scope_type = 'ROLE' AND JSON_CONTAINS(a.scope_json, JSON_QUOTE(:r").append(i).append(")))");
                p.addValue("r" + i, role);
                i++;
            }
            vis.append(" OR (a.scope_type = 'POSITION' AND JSON_CONTAINS(a.scope_json, JSON_QUOTE(:pos)))");
            p.addValue("pos", Ctx.get().position() == null ? "" : Ctx.get().position());
            vis.append(" OR (a.scope_type = 'USER' AND JSON_CONTAINS(a.scope_json, JSON_QUOTE(:uid)))");
            p.addValue("uid", String.valueOf(Ctx.get().id()));
            vis.append(")");
            w.append(vis);
        }
        String from = " FROM announcements a JOIN users u ON u.id = a.sender_id " + w;
        return db.page("SELECT COUNT(*) " + from,
                """
                SELECT a.id, a.title, a.scope_type, a.scope_json, a.created_at, u.name AS author,
                       (SELECT COUNT(*) FROM announcement_reads r WHERE r.announcement_id = a.id) AS read_count
                """ + from + " ORDER BY a.created_at DESC",
                p, page, size);
    }

    public Map<String, Object> detail(long id) {
        Map<String, Object> a = db.one("""
            SELECT a.*, u.name AS author FROM announcements a JOIN users u ON u.id = a.sender_id WHERE a.id = :id
            """, new MapSqlParameterSource("id", id));
        if (a == null) throw new BizException("公告不存在");
        a.put("readCount", db.count("SELECT COUNT(*) FROM announcement_reads WHERE announcement_id = :id",
                new MapSqlParameterSource("id", id)));
        a.put("readers", db.list("""
            SELECT u.name, u.department, r.read_at FROM announcement_reads r
            JOIN users u ON u.id = r.user_id WHERE r.announcement_id = :id ORDER BY r.read_at DESC
            """, new MapSqlParameterSource("id", id)));
        return a;
    }

    public Map<String, Object> markRead(long id) {
        db.update("INSERT IGNORE INTO announcement_reads (announcement_id, user_id) VALUES (:id, :uid)",
                new MapSqlParameterSource("id", id).addValue("uid", Ctx.get().id()));
        return Map.of("ok", true);
    }

    public void delete(long id) {
        Ctx.requireAdmin();
        db.update("DELETE FROM announcements WHERE id = :id", new MapSqlParameterSource("id", id));
    }

    /** 可选通知对象：角色 / 岗位 / 人员。 */
    public Map<String, Object> targets() {
        return Map.of(
                "roles", db.list("SELECT code, name FROM roles ORDER BY sort"),
                "positions", db.list("SELECT name FROM positions ORDER BY sort"),
                "users", db.list("SELECT id, name, department FROM users WHERE status = 'ACTIVE' AND builtin = 0 ORDER BY name"));
    }
}
