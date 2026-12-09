package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import com.tiaoxiu.v4.common.PageData;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

@Service
public class LeaveService {
    private final Db db;
    private final RuleService rule;
    private final HolidayService holidays;
    private final BalanceService balance;
    private final LogService logs;

    public LeaveService(Db db, RuleService rule, HolidayService holidays, BalanceService balance, LogService logs) {
        this.db = db;
        this.rule = rule;
        this.holidays = holidays;
        this.balance = balance;
        this.logs = logs;
    }

    public static final int MAX_BATCH = 10;

    public PageData<Map<String, Object>> query(Map<String, Object> f, int page, int size, Long forceUserId) {
        return query(f, page, size, forceUserId, true);
    }

    private PageData<Map<String, Object>> query(Map<String, Object> f, int page, int size, Long forceUserId,
                                                boolean capSize) {
        Map<String, Object> where = new HashMap<>();
        StringBuilder w = new StringBuilder(" WHERE 1=1 ");
        if (forceUserId != null) { w.append(" AND l.user_id = :forceUid "); where.put("forceUid", forceUserId); }
        String kw = str(f, "keyword");
        if (kw != null && !kw.isBlank()) {
            w.append(" AND (u.name LIKE :kw OR l.remark LIKE :kw OR u.username LIKE :kw) ");
            where.put("kw", "%" + kw.trim() + "%");
        }
        if (str(f, "dateFrom") != null) { w.append(" AND l.use_date >= :from "); where.put("from", str(f, "dateFrom")); }
        if (str(f, "dateTo") != null) { w.append(" AND l.use_date <= :to "); where.put("to", str(f, "dateTo")); }

        // 调休时段 / 使用时长 / 来源（我的调休组合查询）
        if (str(f, "startFrom") != null) { w.append(" AND l.start_time >= :stFrom "); where.put("stFrom", str(f, "startFrom")); }
        if (str(f, "startTo") != null) { w.append(" AND l.start_time <= :stTo "); where.put("stTo", str(f, "startTo")); }
        if (str(f, "hoursFrom") != null) { w.append(" AND l.hours >= :hFrom "); where.put("hFrom", str(f, "hoursFrom")); }
        if (str(f, "hoursTo") != null) { w.append(" AND l.hours <= :hTo "); where.put("hTo", str(f, "hoursTo")); }
        if (str(f, "origin") != null && !str(f, "origin").isBlank()) { w.append(" AND l.origin = :origin "); where.put("origin", Integer.parseInt(str(f, "origin"))); }
        if (str(f, "dept") != null && !str(f, "dept").isBlank()) { w.append(" AND u.department = :dept "); where.put("dept", str(f, "dept")); }
        if (str(f, "position") != null && !str(f, "position").isBlank()) { w.append(" AND u.position = :pos "); where.put("pos", str(f, "position")); }
        if (str(f, "userId") != null) { w.append(" AND l.user_id = :uid "); where.put("uid", Long.parseLong(str(f, "userId"))); }
        if (str(f, "hours") != null && !str(f, "hours").isBlank()) {
            w.append(" AND l.hours = :hrs "); where.put("hrs", Double.parseDouble(str(f, "hours").trim()));
        }
        if (str(f, "origin") != null && !str(f, "origin").isBlank()) {
            w.append(" AND l.origin = :org "); where.put("org", Integer.parseInt(str(f, "origin").trim()));
        }
        if ("NORMAL".equals(str(f, "status")) || "VOID".equals(str(f, "status"))) {
            w.append(" AND l.status = :st "); where.put("st", str(f, "status"));
        }
        if ("true".equals(String.valueOf(f.get("excludeVoid")))) w.append(" AND l.status = 'NORMAL' ");

        String base = """
            FROM leave_records l
            JOIN users u ON u.id = l.user_id
            LEFT JOIN users op ON op.id = l.created_by
            """ + w;
        String listSql =
                """
                SELECT l.id, l.biz_no, l.user_id, u.name, u.username, u.department, u.position,
                       l.use_date, CAST(l.start_time AS CHAR) AS start_time, CAST(l.end_time AS CHAR) AS end_time,
                       l.hours, l.raw_hours, l.deducted_hours,
                       l.calc_mode, l.status, l.remark,
                       l.source, l.origin, l.appeal_id AS appealId, l.dispute_id AS disputeId, l.void_reason, l.created_at, op.name AS operator
                """ + base + " ORDER BY " + orderBy(f, "l", "u") + ", l.id DESC";
        return capSize ? db.page("SELECT COUNT(*) " + base, listSql, new MapSqlParameterSource(where), page, size)
                : db.pageUnbounded("SELECT COUNT(*) " + base, listSql, new MapSqlParameterSource(where), page, size);
    }

    /** 排序白名单（字段白名单映射，杜绝 SQL 注入）。 */
    /** 排序白名单：支持 sort=a,b 双列组合，字段名只做映射，不拼 SQL。 */
    static String orderBy(Map<String, Object> f, String alias, String userAlias) {
        String[] keys = (str(f, "sort") == null ? "" : str(f, "sort")).split(",");
        String[] dirs = (str(f, "order") == null ? "" : str(f, "order")).split(",");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(keys.length, 2); i++) {
            String col = switch (keys[i].trim()) {
                case "date" -> alias + ".use_date";
                case "name" -> userAlias + ".name";
                case "hours" -> alias + ".hours";
                
                case "created" -> alias + ".created_at";
                default -> alias + ".use_date";
            };
            String dir = (i < dirs.length && "asc".equalsIgnoreCase(dirs[i].trim())) ? "ASC" : "DESC";
            if (sb.length() > 0) sb.append(", ");
            sb.append(col).append(" ").append(dir);
        }
        return sb.length() == 0 ? alias + ".use_date DESC" : sb.toString();
    }


    public Map<String, Object> get(long id) {
        Map<String, Object> r = db.one("""
            SELECT l.id, l.biz_no, l.user_id, u.name, u.department, u.position, l.use_date,
                   CAST(l.start_time AS CHAR) AS start_time, CAST(l.end_time AS CHAR) AS end_time,
                   l.hours, l.raw_hours, l.deducted_hours, l.calc_mode, l.status, l.remark,
                   l.source, l.origin, l.appeal_id, l.dispute_id, l.void_at, l.void_by, l.void_reason,
                   l.restored_at, l.restored_by, l.restore_reason, l.created_by, l.created_at, l.updated_at
            FROM leave_records l JOIN users u ON u.id = l.user_id WHERE l.id = :id
            """, new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("调休记录不存在");
        return r;
    }

    public record LvReq(Long userId, String date, String start, String end, String remark, Long appealId, String calcMode) {}

    public Map<String, Object> prepare(LvReq r) {
        if (r.userId() == null) throw new BizException("请选择员工");
        if (r.date() == null || r.date().isBlank()) throw new BizException("请选择调休日期");
        LocalDate d;
        try { d = LocalDate.parse(r.date()); } catch (Exception e) { throw new BizException("调休日期格式不正确"); }

        Map<String, Object> u = db.one("SELECT id, name, status FROM users WHERE id = :id",
                new MapSqlParameterSource("id", r.userId()));
        if (u == null) throw new BizException("员工不存在");
        if (!"ACTIVE".equals(Db.str(u, "status")))
            throw new BizException("该账号当前状态不可录入数据");

        String calcMode = RuleService.STANDARD.equalsIgnoreCase(r.calcMode()) ? RuleService.STANDARD : RuleService.AUTO;
        String dt = holidays.dayType(d);
        if ("RESTDAY".equals(dt) || "HOLIDAY".equals(dt) || "LEGAL".equals(dt))
            throw new BizException("调休不能选择节假日或周末（补班日除外），该日类型为："
                    + ("HOLIDAY".equals(dt) || "LEGAL".equals(dt) ? "法定节假日" : "法定休息日"));

        RuleService.Span sp = rule.leaveSpan(r.start(), r.end(), calcMode);
        if (!sp.ok()) throw new BizException(sp.err());
        int s = RuleService.tmin(r.start()), e = RuleService.tmin(r.end());
        if (s % 30 != 0 || e % 30 != 0) throw new BizException("调休时间仅支持 30 分钟为一跳");
        double hours = sp.hours();
        if (RuleService.STANDARD.equals(calcMode) && (r.remark() == null || r.remark().isBlank()))
            throw new BizException("标准模式按区间总时长计算，必须在备注中说明休息时间未休息的原因");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("userId", r.userId());
        out.put("date", d);
        out.put("start", LocalTime.parse(pad(r.start())));
        out.put("end", LocalTime.parse(pad(r.end())));
        out.put("hours", hours);
        out.put("rawHours", sp.rawHours());
        out.put("deducted", sp.deducted());
        out.put("calcMode", calcMode);
        out.put("remark", r.remark());
        out.put("dayType", dt);
        return out;
    }

    /** 不允许透支：可用余额必须覆盖本次使用时长（excludeId 用于编辑时排除自身原时长）。 */
    public void checkBalance(Long userId, double hours, Long excludeId) {
        double usedExclude = 0;
        if (excludeId != null) {
            Map<String, Object> old = db.one("SELECT hours FROM leave_records WHERE id = :id AND status = 'NORMAL'",
                    new MapSqlParameterSource("id", excludeId));
            if (old != null) usedExclude = Db.num(old, "hours");
        }
        double avail = Db.num(this.balance.totals(userId), "balance") + usedExclude;
        if (hours > avail + 1e-6) {
            throw new BizException("余额不足：当前可用 " + BalanceService.round(avail)
                    + " 小时，本次需要 " + BalanceService.round(hours) + " 小时，不允许透支");
        }
    }

    /** 导出用：按筛选条件返回全部行（不分页）。 */
    public List<Map<String, Object>> exportRows(Map<String, Object> f) {
        Map<String, Object> q = new HashMap<>(f);
        q.remove("page"); q.remove("size");
        return query(q, 1, 100000, Ctx.get().isManagerSide() ? null : Ctx.get().id(), false).rows();
    }

    @Transactional
    public Map<String, Object> create(LvReq r, String source) {
        Map<String, Object> v = prepare(r);
        checkBalance(r.userId(), ((Number) v.get("hours")).doubleValue(), null);
        String bizNo = nextBizNo((LocalDate) v.get("date"));
        Long id = db.insert("""
            INSERT INTO leave_records (biz_no, user_id, use_date, start_time, end_time, hours, raw_hours,
                                       deducted_hours, calc_mode, status, remark, source, appeal_id, created_by , origin)
            VALUES (:bn, :uid, :d, :st, :en, :h, :raw, :ded, :cm, 'NORMAL', :rm, :src, :apid, :by , CASE :src WHEN 'APPEAL' THEN 1 WHEN 'IMPORT' THEN 2 ELSE 0 END)
            """, new MapSqlParameterSource("bn", bizNo).addValue("uid", v.get("userId"))
                .addValue("d", v.get("date")).addValue("st", v.get("start")).addValue("en", v.get("end"))
                .addValue("h", v.get("hours")).addValue("rm", v.get("remark"))
                .addValue("raw", v.get("rawHours")).addValue("ded", v.get("deducted"))
                .addValue("cm", v.get("calcMode"))
                .addValue("src", source == null ? "ADMIN" : source).addValue("apid", r.appealId())
                .addValue("by", Ctx.get().id()));
        balance.append((Long) v.get("userId"), "USE", -(Double) v.get("hours"), "LV", bizNo, id, (String) v.get("remark"));
        logs.audit("调休记录", "CREATE", bizNo, null, rowSnapshot(id));
        return get(id);
    }

    @Transactional
    public List<Map<String, Object>> createBatch(List<LvReq> list, String source) {
        if (list == null || list.isEmpty()) throw new BizException("请至少填写一条调休记录");
        if (list.size() > MAX_BATCH) throw new BizException("一次最多提交 " + MAX_BATCH + " 条调休记录");
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            try {
                out.add(create(list.get(i), source));
            } catch (BizException e) {
                throw new BizException("第 " + (i + 1) + " 条：" + e.getMessage());
            }
        }
        return out;
    }

    @Transactional
    public Map<String, Object> update(long id, LvReq r) {
        Map<String, Object> old = get(id);
        if ("VOID".equals(Db.str(old, "status"))) throw new BizException("已作废记录不可修改，请先还原");
        Map<String, Object> before = rowSnapshot(id);
        Map<String, Object> v = prepare(r);
        db.update("""
            UPDATE leave_records SET user_id = :uid, use_date = :d, start_time = :st, end_time = :en,
                   hours = :h, raw_hours = :raw, deducted_hours = :ded, calc_mode = :cm, remark = :rm
            WHERE id = :id
            """, new MapSqlParameterSource("uid", v.get("userId")).addValue("d", v.get("date"))
                .addValue("st", v.get("start")).addValue("en", v.get("end"))
                .addValue("h", v.get("hours")).addValue("rm", v.get("remark"))
                .addValue("raw", v.get("rawHours")).addValue("ded", v.get("deducted"))
                .addValue("cm", v.get("calcMode")).addValue("id", id));
        double delta = BalanceService.round(Db.num(old, "hours") - (Double) v.get("hours"));
        balance.append((Long) v.get("userId"), "ADJUST", delta, "LV", Db.str(old, "bizNo"), id,
                "修改记录（时长 " + Db.num(old, "hours") + " → " + v.get("hours") + "）");
        logs.audit("调休记录", "UPDATE", Db.str(old, "bizNo"), before, rowSnapshot(id));
        return get(id);
    }

    @Transactional
    public void voidRecord(long id, String reason) {
        Map<String, Object> r = get(id);
        if ("VOID".equals(Db.str(r, "status"))) throw new BizException("该记录已是作废状态");
        if (reason == null || reason.isBlank()) throw new BizException("请填写作废原因");
        db.update("""
            UPDATE leave_records SET status = 'VOID', void_at = NOW(), void_by = :by, void_reason = :rs WHERE id = :id
            """, new MapSqlParameterSource("by", Ctx.get().id()).addValue("rs", reason).addValue("id", id));
        balance.append(Db.lng(r, "userId"), "ADJUST", Db.num(r, "hours"), "LV", Db.str(r, "bizNo"), id, "作废：" + reason);
        logs.audit("调休记录", "VOID", Db.str(r, "bizNo"), rowSnapshot(id), Map.of("status", "已作废", "reason", reason));
    }

    @Transactional
    public void restore(long id, String reason) {
        Map<String, Object> r = get(id);
        if (!"VOID".equals(Db.str(r, "status"))) throw new BizException("该记录未作废，无需还原");
        if (reason == null || reason.isBlank()) throw new BizException("请填写还原原因");
        db.update("""
            UPDATE leave_records SET status = 'NORMAL', void_at = NULL, void_by = NULL, void_reason = NULL,
                   restored_at = NOW(), restored_by = :by, restore_reason = :rs WHERE id = :id
            """, new MapSqlParameterSource("by", Ctx.get().id()).addValue("rs", reason).addValue("id", id));
        balance.append(Db.lng(r, "userId"), "USE", -Db.num(r, "hours"), "LV", Db.str(r, "bizNo"), id, "还原：" + reason);
        logs.audit("调休记录", "RESTORE", Db.str(r, "bizNo"), Map.of("status", "已作废"), Map.of("status", "正常", "reason", reason));
    }

    private Map<String, Object> rowSnapshot(long id) {
        return db.one("""
            SELECT user_id, use_date, CAST(start_time AS CHAR) AS start_time, CAST(end_time AS CHAR) AS end_time,
                   hours, raw_hours, deducted_hours, calc_mode, status, remark
            FROM leave_records WHERE id = :id
            """, new MapSqlParameterSource("id", id));
    }

    public String nextBizNo(LocalDate date) {
        String p = "LV" + date.toString().replace("-", "");
        Map<String, Object> m = db.one("SELECT MAX(biz_no) AS mx FROM leave_records WHERE biz_no LIKE :p",
                new MapSqlParameterSource("p", p + "%"));
        String mx = Db.str(m, "mx");
        int n = 1;
        if (mx != null && mx.length() > p.length()) {
            try { n = Integer.parseInt(mx.substring(p.length())) + 1; } catch (Exception ignored) {}
        }
        return p + String.format("%02d", n);
    }

    private static String str(Map<String, Object> m, String k) {
        Object v = m.get(k);
        return v == null ? null : String.valueOf(v);
    }

    private static String pad(String t) {
        if (t == null) return null;
        String s = t.trim();
        return s.length() == 5 ? s + ":00" : s;
    }
}
