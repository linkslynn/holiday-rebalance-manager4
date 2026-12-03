package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import com.tiaoxiu.v4.common.R;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 「待审中」聚合：员工在途的补录与记录疑问，供首页/我的加班内嵌展示。 */
@RestController
@RequestMapping("/api/me/pending")
public class PendingController {
    private final Db db;

    public PendingController(Db db) { this.db = db; }

    @GetMapping
    public R pending() {
        long uid = Ctx.get().id();
        List<Map<String, Object>> appeals = db.list("""
            SELECT id, biz_no, kind, status, created_at AS createdAt, payload
            FROM appeals WHERE user_id = :uid AND status = 'PENDING' ORDER BY id DESC LIMIT 20
            """, new MapSqlParameterSource("uid", uid));
        appeals.forEach(x -> x.put("payload", Db.str(x, "payload")));
        List<Map<String, Object>> disputes = db.list("""
            SELECT id, biz_no, target_type, target_no, reason_type, created_at AS createdAt
            FROM disputes WHERE user_id = :uid AND status = 'PENDING' ORDER BY id DESC LIMIT 20
            """, new MapSqlParameterSource("uid", uid));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("appeals", appeals);
        m.put("disputes", disputes);
        m.put("total", appeals.size() + disputes.size());
        return R.ok(m);
    }
}
