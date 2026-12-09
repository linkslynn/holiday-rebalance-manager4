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
 * 记录疑问：字段级修正。
 * 字段权限（与原型 5.3 完全一致）：
 *   DURATION 时长不符 → 仅可改 开始/结束/打卡时间
 *   DATE     日期不符 → 仅可改 加班日期
 *   RATIO    系数有误 → 仅可改 当日日历（拉管理员的日历给员工改）
 *   NOT_MINE 不是我的 → 全置灰，采纳后该记录作废
 *   OTHER    其他     → 不改数据，只回消息
 * 必填规则：DURATION/DATE 凭证必填；RATIO 说明必填；NOT_MINE/OTHER 均非必填。
 */
@Service
public class DisputeService {
    private final Db db;
    private final OvertimeService overtime;
    private final LeaveService leave;
    private final HolidayService holidays;
    private final NotificationService notify;
    private final AttachmentService attachments;
    private final LogService logs;
    private final ObjectMapper om = new ObjectMapper();

    public DisputeService(Db db, OvertimeService overtime, LeaveService leave, HolidayService holidays,
                          NotificationService notify, AttachmentService attachments, LogService logs) {
        this.db = db;
        this.overtime = overtime;
        this.leave = leave;
        this.holidays = holidays;
        this.notify = notify;
        this.attachments = attachments;
        this.logs = logs;
    }

    public static final List<String> REASONS = List.of("DURATION", "DATE", "RATIO", "NOT_MINE", "OTHER");

    @Transactional
    public Map<String, Object> create(String targetType, long targetId, String reasonType,
                                      String remark, Map<String, Object> proposed, List<Long> attIds) {
        Ctx.User me = Ctx.get();
        if (!"OT".equals(targetType) && !"LV".equals(targetType)) throw new BizException("目标记录类型不正确");
        if (!REASONS.contains(reasonType)) throw new BizException("疑问类型不正确");

        Map<String, Object> target = targetType.equals("OT") ? overtime.get(targetId) : leave.get(targetId);
        if (Db.lng(target, "userId") != me.id()) throw new BizException(403, "只能对自己的记录提出疑问");
        boolean isVoidTarget = !"NORMAL".equals(Db.str(target, "status"));
        if (isVoidTarget) {
            long handled = db.count("""
                SELECT COUNT(*) FROM disputes WHERE target_type = :tt AND target_id = :tid AND status <> 'PENDING'
                """, new MapSqlParameterSource("tt", targetType).addValue("tid", targetId));
            if (handled > 0)
                throw new BizException(409, "该记录已处理，可到「我的申请」查看处理结果");
        }

        long pending = db.count("""
            SELECT COUNT(*) FROM disputes WHERE target_type = :tt AND target_id = :tid AND status = 'PENDING'
            """, new MapSqlParameterSource("tt", targetType).addValue("tid", targetId));
        if (pending > 0) throw new BizException("该记录已有一条待处理疑问，请等待管理员处理");

        int attCount = attIds == null ? 0 : attIds.size();
        if (("DURATION".equals(reasonType) || "DATE".equals(reasonType)) && attCount == 0)
            throw new BizException("该疑问类型必须上传凭证（打卡截图或领导知情聊天记录）");
        if (("RATIO".equals(reasonType) || "OTHER".equals(reasonType)) && (remark == null || remark.isBlank()))
            throw new BizException("该疑问类型必须填写说明");
        if ("RATIO".equals(reasonType) && "LV".equals(targetType))
            throw new BizException("调休记录不涉及折算系数，请选择其他疑问类型");

        Map<String, Object> clean = new LinkedHashMap<>();
        if ("DURATION".equals(reasonType)) {
            clean.put("start", s(proposed, "start"));
            clean.put("end", s(proposed, "end"));
            clean.put("clock", s(proposed, "clock"));
        } else if ("DATE".equals(reasonType)) {
            clean.put("date", s(proposed, "date"));
        } else if ("RATIO".equals(reasonType)) {
            clean.put("dayType", s(proposed, "dayType"));
        }

        String no = nextNo();
        long id = db.insert("""
            INSERT INTO disputes (biz_no, target_type, target_id, target_no, user_id, reason_type, remark,
                                  proposed, attachment_count, status)
            VALUES (:no, :tt, :tid, :tno, :uid, :rt, :rm, CAST(:pj AS JSON), :cnt, 'PENDING')
            """, new MapSqlParameterSource("no", no).addValue("tt", targetType).addValue("tid", targetId)
                .addValue("tno", Db.str(target, "bizNo")).addValue("uid", me.id()).addValue("rt", reasonType)
                .addValue("rm", remark).addValue("pj", json(clean)).addValue("cnt", attCount));
        attachments.bind("DISPUTE", id, attIds);
        logs.audit("记录疑问", "CREATE", no, null, Map.of("target", Db.str(target, "bizNo"), "reason", reasonType));
        return detail(id);
    }

    public Map<String, Object> detail(long id) {
        Map<String, Object> r = db.one("""
            SELECT d.*, u.name, u.department, rv.name AS reviewer FROM disputes d
            JOIN users u ON u.id = d.user_id LEFT JOIN users rv ON rv.id = d.reviewer_id
            WHERE d.id = :id
            """, new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("疑问不存在");
        if (!Ctx.get().isManagerSide() && !Ctx.get().id().equals(Db.lng(r, "userId")))
            throw new BizException(403, "无权查看该疑问");
        r.put("proposed", parse(Db.str(r, "proposed")));
        r.put("attachments", attachments.list("DISPUTE", id));
        return r;
    }

    public PageData<Map<String, Object>> query(Map<String, Object> f, int page, int size, Long forceUserId) {
        StringBuilder w = new StringBuilder(" WHERE 1=1 ");
        Map<String, Object> p = new HashMap<>();
        if (forceUserId != null) { w.append(" AND d.user_id = :uid "); p.put("uid", forceUserId); }
        if (s(f, "status") != null && !s(f, "status").isBlank()) {
            if ("PENDING".equals(s(f, "status"))) w.append(" AND d.status = 'PENDING' ");
            else if ("ENDED".equals(s(f, "status"))) w.append(" AND d.status <> 'PENDING' ");
            else { w.append(" AND d.status = :st "); p.put("st", s(f, "status")); }
        }
        if (s(f, "targetType") != null && !s(f, "targetType").isBlank()) {
            w.append(" AND d.target_type = :tt "); p.put("tt", s(f, "targetType"));
        }
        if (s(f, "dateFrom") != null && !s(f, "dateFrom").isBlank()) {
            w.append(" AND DATE(d.created_at) >= :df "); p.put("df", s(f, "dateFrom"));
        }
        if (s(f, "dateTo") != null && !s(f, "dateTo").isBlank()) {
            w.append(" AND DATE(d.created_at) <= :dt "); p.put("dt", s(f, "dateTo"));
        }
        if (s(f, "keyword") != null && !s(f, "keyword").isBlank()) {
            w.append(" AND (u.name LIKE :kw OR d.biz_no LIKE :kw OR d.target_no LIKE :kw) ");
            p.put("kw", "%" + s(f, "keyword").trim() + "%");
        }
        String base = " FROM disputes d JOIN users u ON u.id = d.user_id " + w;
        PageData<Map<String, Object>> pd = db.page("SELECT COUNT(*) " + base,
                """
                SELECT d.id, d.biz_no, d.target_type, d.target_id, d.target_no, d.user_id, u.name, u.department,
                       d.reason_type, d.remark, d.proposed, d.attachment_count, d.status,
                       d.created_at, d.reviewed_at, d.review_remark
                """ + base + " ORDER BY d.created_at DESC", new MapSqlParameterSource(p), page, size);
        for (Map<String, Object> row : pd.rows()) row.put("proposed", parse(Db.str(row, "proposed")));
        return pd;
    }

    @Transactional
    public void withdraw(long id) {
        Ctx.User me = Ctx.get();
        Map<String, Object> r = db.one("SELECT * FROM disputes WHERE id = :id", new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("疑问不存在");
        if (Db.lng(r, "userId") != me.id()) throw new BizException(403, "只能撤回自己的疑问");
        if (!"PENDING".equals(Db.str(r, "status"))) throw new BizException("该疑问已处理，无法撤回");
        db.update("""
            UPDATE disputes SET status = 'WITHDRAWN', reviewed_at = NOW(), review_remark = '员工主动撤回' WHERE id = :id
            """, new MapSqlParameterSource("id", id));
        logs.audit("记录疑问", "WITHDRAW", Db.str(r, "bizNo"), null, null);
    }

    /** 采纳：按疑问类型落地修正，再把结果回给员工。 */
    @Transactional
    public Map<String, Object> accept(long id, String reply) {
        Ctx.requireManager();
        Map<String, Object> d = db.one("SELECT * FROM disputes WHERE id = :id", new MapSqlParameterSource("id", id));
        if (d == null) throw new BizException("疑问不存在");
        if (!"PENDING".equals(Db.str(d, "status"))) throw new BizException("该疑问已处理");

        String tt = Db.str(d, "targetType");
        long targetId = Db.lng(d, "targetId");
        String reason = Db.str(d, "reasonType");
        Map<String, Object> proposed = parse(Db.str(d, "proposed"));
        String changeSummary;

        try {
            changeSummary = applyChange(tt, targetId, reason, proposed, Db.lng(d, "id"));
        } catch (BizException e) {
            throw new BizException("采纳失败：" + e.getMessage());
        }

        db.update("""
            UPDATE disputes SET status = 'ACCEPTED', reviewer_id = :rv, review_remark = :rm, reviewed_at = NOW()
            WHERE id = :id
            """, new MapSqlParameterSource("rv", Ctx.get().id())
                .addValue("rm", reply == null || reply.isBlank() ? "已采纳并更正" : reply).addValue("id", id));

        notify.push(Db.lng(d, "userId"), "DISPUTE_RESULT", "你的疑问已采纳",
                "管理员已采纳你的疑问。" + changeSummary + (reply == null || reply.isBlank() ? "" : " 管理员回复：" + reply),
                "OT".equals(tt) ? "my-overtime" : "my-leave", Db.str(d, "bizNo"));
        logs.audit("记录疑问", "APPROVE", Db.str(d, "bizNo"), null, Map.of("change", changeSummary));
        return detail(id);
    }

    private String applyChange(String tt, long targetId, String reason, Map<String, Object> p, long disputeId) {
        if ("OTHER".equals(reason)) return "该疑问仅作说明，原记录未做改动。";

        if ("OT".equals(tt)) {
            Map<String, Object> r = overtime.get(targetId);
            if ("VOID".equals(Db.str(r, "status"))) return handleVoidOvertime(r, reason, p);
            if ("NOT_MINE".equals(reason)) {
                overtime.voidRecord(targetId, "员工提出「该记录不是我的」，管理员核实后作废");
                db.update("UPDATE overtime_records SET dispute_id = :d WHERE id = :id",
                        new MapSqlParameterSource("d", disputeId).addValue("id", targetId));
                return "原记录已作废，余额已相应回退。";
            }
            if ("RATIO".equals(reason)) {
                String dayType = s(p, "dayType");
                if (dayType == null) throw new BizException("缺少拟修正的日类型");
                holidays.upsert(LocalDate.parse(Db.str(r, "overtimeDate")), dayType, Db.str(r, "holidayName"));
            }
            String date = "DATE".equals(reason) ? s(p, "date") : Db.str(r, "overtimeDate");
            boolean manual = "MANUAL".equals(Db.str(r, "mode"));
            overtime.update(targetId, new OvertimeService.OtReq(
                    Db.lng(r, "userId"), date, Db.str(r, "mode"),
                    "DURATION".equals(reason) ? s(p, "start") : str(r.get("startTime")),
                    "DURATION".equals(reason) ? s(p, "end") : str(r.get("endTime")),
                    "DURATION".equals(reason) ? s(p, "clock") : str(r.get("clockTime")),
                    manual ? Db.num(r, "convertedHours") : null,
                    Db.str(r, "remark"), null, Db.str(r, "calcMode")));
            return "记录已按你提供的信息更正，余额同步调整。";
        }

        Map<String, Object> r = leave.get(targetId);
        if ("NOT_MINE".equals(reason)) {
            leave.voidRecord(targetId, "员工提出「该记录不是我的」，管理员核实后作废");
            db.update("UPDATE leave_records SET dispute_id = :d WHERE id = :id",
                    new MapSqlParameterSource("d", disputeId).addValue("id", targetId));
            return "原记录已作废，余额已相应回退。";
        }
        leave.update(targetId, new LeaveService.LvReq(
                Db.lng(r, "userId"),
                "DATE".equals(reason) ? s(p, "date") : Db.str(r, "useDate"),
                "DURATION".equals(reason) ? s(p, "start") : str(r.get("startTime")),
                "DURATION".equals(reason) ? s(p, "end") : str(r.get("endTime")),
                Db.str(r, "remark"), null, Db.str(r, "calcMode")));
        return "记录已按你提供的信息更正，余额同步调整。";
    }

    @Transactional
    public Map<String, Object> reject(long id, String reason) {
        Ctx.requireManager();
        if (reason == null || reason.isBlank()) throw new BizException("驳回时必须填写原因");
        Map<String, Object> d = db.one("SELECT * FROM disputes WHERE id = :id", new MapSqlParameterSource("id", id));
        if (d == null) throw new BizException("疑问不存在");
        if (!"PENDING".equals(Db.str(d, "status"))) throw new BizException("该疑问已处理");
        db.update("""
            UPDATE disputes SET status = 'REJECTED', reviewer_id = :rv, review_remark = :rm, reviewed_at = NOW()
            WHERE id = :id
            """, new MapSqlParameterSource("rv", Ctx.get().id()).addValue("rm", reason).addValue("id", id));
        notify.push(Db.lng(d, "userId"), "DISPUTE_RESULT", "你的疑问未通过",
                "原因：" + reason + "（原记录保持现状）", "my-applications", Db.str(d, "bizNo"));
        logs.audit("记录疑问", "REJECT", Db.str(d, "bizNo"), null, Map.of("reason", reason));
        return detail(id);
    }

    private String nextNo() {
        String day = LocalDate.now().toString().replace("-", "");
        String p = "DP" + day;
        Map<String, Object> m = db.one("SELECT MAX(biz_no) AS mx FROM disputes WHERE biz_no LIKE :p",
                new MapSqlParameterSource("p", p + "%"));
        String mx = Db.str(m, "mx");
        int n = 1;
        if (mx != null && mx.length() > p.length()) {
            try { n = Integer.parseInt(mx.substring(p.length())) + 1; } catch (Exception ignored) {}
        }
        return p + String.format("%03d", n);
    }

    private String json(Object o) {
        try { return om.writeValueAsString(o); } catch (Exception e) { return "{}"; }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String json) {
        if (json == null) return new LinkedHashMap<>();
        try { return om.readValue(json, Map.class); } catch (Exception e) { return new LinkedHashMap<>(); }
    }

    private static String s(Map<String, Object> m, String k) {
        if (m == null) return null;
        Object v = m.get(k);
        return v == null || String.valueOf(v).isBlank() ? null : String.valueOf(v);
    }

    private static String str(Object v) {
        if (v == null) return null;
        String s = String.valueOf(v);
        return s.length() > 5 ? s.substring(0, 5) : s;
    }

    /** 作废记录的疑问采纳：拟修正值与原记录完全一致 → 还原；否则保留作废并新增修正记录。 */
    private String handleVoidOvertime(Map<String, Object> r, String reason, Map<String, Object> p) {
        long id = Db.lng(r, "id");
        String origDate = Db.str(r, "overtimeDate");
        String origStart = hhmm(r.get("startTime"));
        String origEnd = hhmm(r.get("endTime"));
        String origType = Db.str(r, "dayType");

        String date = s(p, "date") != null ? s(p, "date") : origDate;
        String start = s(p, "start") != null ? s(p, "start") : origStart;
        String end = s(p, "end") != null ? s(p, "end") : origEnd;
        String dayType = s(p, "dayType");

        boolean same = origDate.equals(date) && eq(origStart, start) && eq(origEnd, end)
                && (dayType == null || dayType.equals(origType));
        if (same) {
            overtime.restore(id, "疑问采纳：拟修正值与原记录一致，恢复为正常记录");
            return "经核对与原记录一致，已恢复为正常记录。";
        }
        overtime.create(new OvertimeService.OtReq(Db.lng(r, "userId"), date, Db.str(r, "mode"),
                start, end, hhmm(r.get("clockTime")), null,
                "疑问采纳：按修正值新建（原记录 " + Db.str(r, "bizNo") + " 保持作废）",
                null, Db.str(r, "calcMode")), "DISPUTE");
        return "修正值与原记录不一致：原作废记录保留，已新增一条修正后的记录。";
    }

    private static String hhmm(Object o) {
        String v = o == null ? "" : String.valueOf(o);
        return v.length() >= 5 ? v.substring(0, 5) : v;
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }
}
