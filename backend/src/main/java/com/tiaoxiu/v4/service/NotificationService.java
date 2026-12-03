package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import com.tiaoxiu.v4.common.PageData;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class NotificationService {
    private final Db db;

    public NotificationService(Db db) { this.db = db; }

    public void push(long userId, String type, String title, String content, String link, String refNo) {
        db.insert("""
            INSERT INTO notifications (user_id, type, title, content, link, ref_no)
            VALUES (:uid, :t, :ti, :c, :l, :r)
            """, new MapSqlParameterSource("uid", userId).addValue("t", type).addValue("ti", title)
                .addValue("c", content).addValue("l", link).addValue("r", refNo));
    }

    public PageData<Map<String, Object>> list(int page, int size, String onlyUnread) {
        long uid = Ctx.get().id();
        String where = " WHERE user_id = :uid " + ("1".equals(onlyUnread) ? " AND read_at IS NULL " : "");
        return db.page("SELECT COUNT(*) FROM notifications" + where,
                "SELECT id, type, title, content, link, ref_no, read_at, created_at FROM notifications" + where
                        + " ORDER BY created_at DESC, id DESC",
                new MapSqlParameterSource("uid", uid), page, size);
    }

    public long unreadCount() {
        return db.count("SELECT COUNT(*) FROM notifications WHERE user_id = :uid AND read_at IS NULL",
                new MapSqlParameterSource("uid", Ctx.get().id()));
    }

    public void markRead(long id) {
        db.update("UPDATE notifications SET read_at = NOW() WHERE id = :id AND user_id = :uid AND read_at IS NULL",
                new MapSqlParameterSource("id", id).addValue("uid", Ctx.get().id()));
    }

    public void markAllRead() {
        db.update("UPDATE notifications SET read_at = NOW() WHERE user_id = :uid AND read_at IS NULL",
                new MapSqlParameterSource("uid", Ctx.get().id()));
    }

    /** 消息中心首页：个人消息 + 我可见的公告，合并成一条时间线。 */
    public List<Map<String, Object>> timeline(int limit, String keyword) {
        Ctx.User me = Ctx.get();
        List<Map<String, Object>> list = db.list("""
            SELECT n.id, 'MESSAGE' AS kind, n.type, n.title, n.content, n.link, n.ref_no,
                   n.read_at, n.created_at,
                   (SELECT COUNT(*) FROM notifications x WHERE x.user_id = n.user_id AND x.read_at IS NULL) AS dummy
            FROM notifications n WHERE n.user_id = :uid
              AND (:kw IS NULL OR n.title LIKE :kw OR n.content LIKE :kw)
            ORDER BY n.created_at DESC LIMIT :lim
            """, new MapSqlParameterSource("uid", me.id()).addValue("lim", limit).addValue("kw", likeOf(keyword)));
        for (Map<String, Object> m : list) m.remove("dummy");

        List<Map<String, Object>> anns = db.list("""
            SELECT a.id, 'ANNOUNCEMENT' AS kind, 'ANNOUNCEMENT' AS type, a.title, a.body_html AS content,
                   'messages' AS link, NULL AS ref_no, r.read_at, a.created_at
            FROM announcements a
            LEFT JOIN announcement_reads r ON r.announcement_id = a.id AND r.user_id = :uid
            WHERE a.status = 'PUBLISHED'
              AND (a.scope_type = 'ALL'
                   OR (a.scope_type = 'ROLE' AND JSON_CONTAINS(a.scope_json, JSON_QUOTE(:role)))
                   OR (a.scope_type = 'POSITION' AND JSON_CONTAINS(a.scope_json, JSON_QUOTE(:position)))
                   OR (a.scope_type = 'USER' AND JSON_CONTAINS(a.scope_json, CAST(:uidStr AS JSON))))
              AND (:kw IS NULL OR a.title LIKE :kw OR a.body_html LIKE :kw)
            ORDER BY a.created_at DESC LIMIT :lim
            """, new MapSqlParameterSource("uid", me.id()).addValue("lim", limit)
                .addValue("role", me.roles().contains("ADMIN") ? "ADMIN" : me.roles().contains("CLERK") ? "CLERK" : "EMPLOYEE")
                .addValue("position", me.position())
                .addValue("uidStr", String.valueOf(me.id())).addValue("kw", likeOf(keyword)));

        List<Map<String, Object>> all = new java.util.ArrayList<>(list);
        all.addAll(anns);
        all.sort((a, b) -> String.valueOf(b.get("createdAt")).compareTo(String.valueOf(a.get("createdAt"))));
        return all.size() > limit ? all.subList(0, limit) : all;
    }

    private static String likeOf(String kw) {
        return kw == null || kw.isBlank() ? null : "%" + kw.trim() + "%";
    }

    public Map<String, Object> summary() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("unread", unreadCount());
        return m;
    }
}
