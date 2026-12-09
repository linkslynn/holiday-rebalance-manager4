package com.tiaoxiu.v4.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import com.tiaoxiu.v4.common.PageData;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/**
 * 员工补录：加班补录 / 调休补录。
 * 审批通过 → 落正式台账（source=APPEAL）；驳回 → 只回消息不动数据。
 */
@Service
public class AppealService {
    private final Db db;
    private final OvertimeService overtime;
    private final LeaveService leave;
    private final NotificationService notify;
    private final AttachmentService attachments;
    private final LogService logs;
    private final ObjectMapper om = new ObjectMapper();

    public AppealService(Db db, OvertimeService overtime, LeaveService leave,
                         NotificationService notify, AttachmentService attachments, LogService logs) {
        this.db = db;
        this.overtime = overtime;
        this.leave = leave;
        this.notify = notify;
        this.attachments = attachments;
        this.logs = logs;
    }

    @Transactional
    public Map<String, Object> create(String kind, Map<String, Object> payload, List<Long> attIds) {
        Ctx.User me = Ctx.get();
        if (!"OT".equals(kind) && !"LV".equals(kind)) throw new BizException("申请类型不正确");
        if (attIds == null || attIds.isEmpty())
            throw new BizException("补录必须上传打卡证明或领导批准的聊天截图");

        // 先用正式规则预校验一次，避免脏申请流入审批
        if ("OT".equals(kind)) {
            Map<String, Object> v = overtime.prepare(new OvertimeService.OtReq(me.id(), s(payload, "date"),
                    s(payload, "mode"), s(payload, "start"), s(payload, "end"), s(payload, "clock"),
                    d(payload, "convertedHours"), s(payload, "remark"), null, s(payload, "calcMode")));
            // 把校验后的折算结果固化进 payload：审批列表直接展示，避免前端猜
            payload.put("convertedHours", v.get("converted"));
            payload.put("hours", v.get("rawHours"));
            payload.put("deducted", v.get("deducted"));
            payload.put("dayType", v.get("dayType"));
            payload.put("ratio", v.get("ratio"));
            // P1-02：提交阶段就拦截与正式台账/在途申请重复的时段
            overtime.assertNotDuplicated(me.id(), s(payload, "date"), s(payload, "start"));
        } else {
            Map<String, Object> v = leave.prepare(new LeaveService.LvReq(me.id(), s(payload, "date"),
                    s(payload, "start"), s(payload, "end"), s(payload, "remark"), null, s(payload, "calcMode")));
            payload.put("hours", v.get("hours"));
            payload.put("rawHours", v.get("rawHours"));
            payload.put("deducted", v.get("deducted"));
            // 余额不足在提交阶段就拦（不允许出现透支申请）
            leave.checkBalance(me.id(), ((Number) v.get("hours")).doubleValue(), null);
        }

        // 幂等：5 分钟内同类型同 payload 的重复提交直接返回原单（防连点）
        Map<String, Object> dup = db.one("""
            SELECT id FROM appeals
            WHERE user_id = :uid AND kind = :kind AND status = 'PENDING'
              AND payload = CAST(:payload AS JSON)
              AND created_at >= DATE_SUB(NOW(), INTERVAL 5 MINUTE)
            ORDER BY id DESC LIMIT 1
            """, new MapSqlParameterSource("uid", me.id()).addValue("kind", kind)
                .addValue("payload", json(payload)));
        if (dup != null) return detail(Db.lng(dup, "id"));

        String no = nextNo(kind.equals("OT") ? "AP" : "AP");
        Long id = db.insert("""
            INSERT INTO appeals (biz_no, kind, user_id, status, payload, attachment_count)
            VALUES (:no, :kind, :uid, 'PENDING', CAST(:payload AS JSON), :cnt)
            """, new MapSqlParameterSource("no", no).addValue("kind", kind).addValue("uid", me.id())
                .addValue("payload", json(payload)).addValue("cnt", attIds.size()));
        attachments.bind("APPEAL", id, attIds);
        logs.audit("补录申请", "CREATE", no, null, payload);
        return detail(id);
    }

    public Map<String, Object> detail(long id) {
        Map<String, Object> r = db.one("""
            SELECT a.*, u.name, u.department, u.position, rv.name AS reviewer
            FROM appeals a JOIN users u ON u.id = a.user_id
            LEFT JOIN users rv ON rv.id = a.reviewer_id
            WHERE a.id = :id
            """, new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("申请不存在");
        if (!Ctx.get().isManagerSide() && !Ctx.get().id().equals(Db.lng(r, "userId")))
            throw new BizException(403, "无权查看该申请");
        r.put("payload", parse(Db.str(r, "payload")));
        r.put("attachments", attachments.list("APPEAL", id));
        return r;
    }

    public PageData<Map<String, Object>> query(Map<String, Object> f, int page, int size, Long forceUserId) {
        StringBuilder w = new StringBuilder(" WHERE 1=1 ");
        Map<String, Object> p = new HashMap<>();
        if (forceUserId != null) { w.append(" AND a.user_id = :uid "); p.put("uid", forceUserId); }
        if (s(f, "kind") != null && !s(f, "kind").isBlank()) { w.append(" AND a.kind = :kind "); p.put("kind", s(f, "kind")); }
        if (s(f, "status") != null && !s(f, "status").isBlank()) {
            if ("PENDING".equals(s(f, "status"))) w.append(" AND a.status = 'PENDING' ");
            else if ("ENDED".equals(s(f, "status"))) w.append(" AND a.status <> 'PENDING' ");
            else { w.append(" AND a.status = :st "); p.put("st", s(f, "status")); }
        }
        if (s(f, "dateFrom") != null && !s(f, "dateFrom").isBlank()) {
            w.append(" AND JSON_UNQUOTE(JSON_EXTRACT(a.payload, '$.date')) >= :df ");
            p.put("df", s(f, "dateFrom"));
        }
        if (s(f, "dateTo") != null && !s(f, "dateTo").isBlank()) {
            w.append(" AND JSON_UNQUOTE(JSON_EXTRACT(a.payload, '$.date')) <= :dt ");
            p.put("dt", s(f, "dateTo"));
        }
        if (s(f, "keyword") != null && !s(f, "keyword").isBlank()) {
            w.append(" AND (u.name LIKE :kw OR a.biz_no LIKE :kw) "); p.put("kw", "%" + s(f, "keyword").trim() + "%");
        }
        String base = " FROM appeals a JOIN users u ON u.id = a.user_id " + w;
        PageData<Map<String, Object>> pd = db.page("SELECT COUNT(*) " + base,
                """
                SELECT a.id, a.biz_no, a.kind, a.user_id, u.name, u.department, a.status, a.payload,
                       a.attachment_count, a.created_at, a.reviewed_at, a.review_remark
                """ + base + " ORDER BY a.created_at DESC", new MapSqlParameterSource(p), page, size);
        for (Map<String, Object> row : pd.rows()) row.put("payload", parse(Db.str(row, "payload")));
        return pd;
    }

    @Transactional
    public void withdraw(long id) {
        Ctx.User me = Ctx.get();
        Map<String, Object> r = db.one("SELECT * FROM appeals WHERE id = :id", new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("申请不存在");
        if (Db.lng(r, "userId") != me.id()) throw new BizException(403, "只能撤回自己的申请");
        if (!"PENDING".equals(Db.str(r, "status"))) throw new BizException("该申请已处理，无法撤回");
        db.update("""
            UPDATE appeals SET status = 'WITHDRAWN', reviewed_at = NOW(), review_remark = '员工主动撤回' WHERE id = :id
            """, new MapSqlParameterSource("id", id));
        logs.audit("补录申请", "WITHDRAW", Db.str(r, "bizNo"), null, null);
    }

    @Transactional
    public Map<String, Object> approve(long id, String remark) {
        Ctx.requireManager();
        Map<String, Object> r = db.one("SELECT * FROM appeals WHERE id = :id", new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("申请不存在");
        if (!"PENDING".equals(Db.str(r, "status"))) throw new BizException("该申请已处理");
        Map<String, Object> pl = parse(Db.str(r, "payload"));
        long uid = Db.lng(r, "userId");
        String kind = Db.str(r, "kind");

        // 审批前先查冲突：命中冲突只置状态并回消息，不靠抛异常表达业务分支（避免事务被标记回滚）
        if ("OT".equals(kind) && overtime.isDuplicated(uid, s(pl, "date"), s(pl, "start"))) {
            String msg = "入账冲突：该员工当天同一开始时间已有正式加班记录，未重复入账";
            markReviewed(id, "CONFLICT", msg);
            notify.push(uid, "APPEAL_RESULT", "你的补录出现入账冲突", msg + "。如认为原记录有误，请改用「记录疑问」提交更正。",
                    "my-applications", Db.str(r, "bizNo"));
            logs.audit("补录审批", "CONFLICT", Db.str(r, "bizNo"), null, Map.of("reason", msg));
            return detail(id);
        }

        try {
            if ("OT".equals(kind)) {
                overtime.create(new OvertimeService.OtReq(uid, s(pl, "date"), s(pl, "mode"), s(pl, "start"),
                        s(pl, "end"), s(pl, "clock"), d(pl, "convertedHours"), s(pl, "remark"), id,
                        s(pl, "calcMode")), "APPEAL");
            } else {
                try {
                    leave.create(new LeaveService.LvReq(uid, s(pl, "date"), s(pl, "start"), s(pl, "end"),
                            s(pl, "remark"), id, s(pl, "calcMode")), "APPEAL");
                } catch (BizException be) {
                    if (be.getMessage() != null && be.getMessage().contains("余额不足"))
                        throw new BizException("无法通过：" + be.getMessage() + "，请驳回或调整后重提");
                    throw be;
                }
            }
        } catch (BizException e) {
            if (e.getMessage() != null && e.getMessage().contains("已有加班记录")) {
                markReviewed(id, "CONFLICT", "入账冲突：" + e.getMessage());
                notify.push(uid, "APPEAL_RESULT", "你的补录出现入账冲突",
                        "原因：" + e.getMessage() + "。请改用「记录疑问」提交更正。", "my-applications", Db.str(r, "bizNo"));
                return detail(id);
            }
            throw e;
        }
        markReviewed(id, "APPROVED", remark == null ? "核对无误，已记录" : remark);
        notify.push(uid, "APPEAL_RESULT", "你的" + ("OT".equals(kind) ? "加班" : "调休") + "补录已通过",
                "已核对无误并记录入账。" + (remark == null ? "" : "管理员备注：" + remark),
                "OT".equals(kind) ? "my-overtime" : "my-leave", Db.str(r, "bizNo"));
        logs.audit("补录审批", "APPROVE", Db.str(r, "bizNo"), null, Map.of("remark", String.valueOf(remark)));
        return detail(id);
    }

    @Transactional
    public Map<String, Object> reject(long id, String reason) {
        Ctx.requireManager();
        if (reason == null || reason.isBlank()) throw new BizException("驳回时必须填写原因");
        Map<String, Object> r = db.one("SELECT * FROM appeals WHERE id = :id", new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("申请不存在");
        if (!"PENDING".equals(Db.str(r, "status"))) throw new BizException("该申请已处理");
        markReviewed(id, "REJECTED", reason);
        notify.push(Db.lng(r, "userId"), "APPEAL_RESULT",
                "你的" + ("OT".equals(Db.str(r, "kind")) ? "加班" : "调休") + "补录未通过",
                "原因：" + reason, "my-applications", Db.str(r, "bizNo"));
        logs.audit("补录审批", "REJECT", Db.str(r, "bizNo"), null, Map.of("reason", reason));
        return detail(id);
    }

    private void markReviewed(long id, String status, String remark) {
        db.update("""
            UPDATE appeals SET status = :st, reviewer_id = :rv, review_remark = :rm, reviewed_at = NOW() WHERE id = :id
            """, new MapSqlParameterSource("st", status).addValue("rv", Ctx.get().id())
                .addValue("rm", remark).addValue("id", id));
    }

    private String nextNo(String prefix) {
        String day = LocalDate.now().toString().replace("-", "");
        String p = prefix + day;
        Map<String, Object> m = db.one("SELECT MAX(biz_no) AS mx FROM appeals WHERE biz_no LIKE :p",
                new MapSqlParameterSource("p", p + "%"));
        String mx = Db.str(m, "mx");
        int n = 1;
        if (mx != null && mx.length() > p.length()) {
            try { n = Integer.parseInt(mx.substring(p.length())) + 1; } catch (Exception ignored) {}
        }
        return p + String.format("%03d", n);
    }

    private String json(Object o) {
        try { return om.writeValueAsString(o); } catch (Exception e) { throw new BizException("申请内容格式不正确"); }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String json) {
        if (json == null) return Map.of();
        try { return om.readValue(json, Map.class); } catch (Exception e) { return Map.of(); }
    }

    static String s(Map<String, Object> m, String k) {
        Object v = m.get(k);
        return v == null ? null : String.valueOf(v);
    }

    static Double d(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null || String.valueOf(v).isBlank()) return null;
        if (v instanceof Number n) return n.doubleValue();
        try { return Double.parseDouble(String.valueOf(v)); } catch (Exception e) { return null; }
    }
}
