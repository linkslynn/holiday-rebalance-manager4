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
public class OvertimeService {
    private final Db db;
    private final RuleService rule;
    private final HolidayService holidays;
    private final ConfigService cfg;
    private final BalanceService balance;
    private final LogService logs;

    public OvertimeService(Db db, RuleService rule, HolidayService holidays, ConfigService cfg,
                           BalanceService balance, LogService logs) {
        this.db = db;
        this.rule = rule;
        this.holidays = holidays;
        this.cfg = cfg;
        this.balance = balance;
        this.logs = logs;
    }

    public static final int MAX_BATCH = 5;

    // ---------------- 查询 ----------------
    public PageData<Map<String, Object>> query(Map<String, Object> f, int page, int size, Long forceUserId) {
        Map<String, Object> where = new HashMap<>();
        StringBuilder w = new StringBuilder(" WHERE 1=1 ");
        if (forceUserId != null) { w.append(" AND o.user_id = :forceUid "); where.put("forceUid", forceUserId); }
        String kw = str(f, "keyword");
        if (kw != null && !kw.isBlank()) {
            w.append(" AND (u.name LIKE :kw OR o.remark LIKE :kw OR u.username LIKE :kw) ");
            where.put("kw", "%" + kw.trim() + "%");
        }
        if (str(f, "dateFrom") != null) { w.append(" AND o.overtime_date >= :from "); where.put("from", str(f, "dateFrom")); }
        if (str(f, "dateTo") != null) { w.append(" AND o.overtime_date <= :to "); where.put("to", str(f, "dateTo")); }
        if (str(f, "dept") != null && !str(f, "dept").isBlank()) { w.append(" AND u.department = :dept "); where.put("dept", str(f, "dept")); }
        if (str(f, "position") != null && !str(f, "position").isBlank()) { w.append(" AND u.position = :pos "); where.put("pos", str(f, "position")); }
        if (str(f, "userId") != null) { w.append(" AND o.user_id = :uid "); where.put("uid", Long.parseLong(str(f, "userId"))); }
        if ("NORMAL".equals(str(f, "status")) || "VOID".equals(str(f, "status"))) {
            w.append(" AND o.status = :st "); where.put("st", str(f, "status"));
        }
        if ("true".equals(String.valueOf(f.get("excludeVoid")))) w.append(" AND o.status = 'NORMAL' ");

        String base = """
            FROM overtime_records o
            JOIN users u ON u.id = o.user_id
            LEFT JOIN users op ON op.id = o.created_by
            """ + w;
        MapSqlParameterSource p = new MapSqlParameterSource(where);
        return db.page("SELECT COUNT(*) " + base,
                """
                SELECT o.id, o.biz_no, o.user_id, u.name, u.username, u.department, u.position,
                       o.overtime_date, o.day_type, o.holiday_name, o.start_time, o.end_time, o.cross_day,
                       o.clock_time, o.raw_hours, o.ratio, o.converted_hours, o.mode, o.source, o.status,
                       o.remark, o.void_reason, o.created_at, o.updated_at,
                       op.name AS operator
                """ + base + " ORDER BY o.overtime_date DESC, o.id DESC",
                p, page, size);
    }

    public Map<String, Object> get(long id) {
        Map<String, Object> r = db.one("""
            SELECT o.*, u.name, u.department, u.position FROM overtime_records o
            JOIN users u ON u.id = o.user_id WHERE o.id = :id
            """, new MapSqlParameterSource("id", id));
        if (r == null) throw new BizException("加班记录不存在");
        return r;
    }

    // ---------------- 写入 ----------------
    public record OtReq(Long userId, String date, String mode, String start, String end,
                        String clock, Double convertedHours, String remark, Long appealId) {}

    /** 校验并返回归一化后的入库字段；出错抛 BizException（前端即时校验同口径）。 */
    public Map<String, Object> prepare(OtReq r) {
        if (r.userId() == null) throw new BizException("请选择员工");
        if (r.date() == null || r.date().isBlank()) throw new BizException("请选择加班日期");
        LocalDate d;
        try { d = LocalDate.parse(r.date()); } catch (Exception e) { throw new BizException("加班日期格式不正确"); }
        if (d.isAfter(LocalDate.now().plusDays(1))) throw new BizException("加班日期不能晚于明天");

        Map<String, Object> u = db.one("SELECT id, name, status FROM users WHERE id = :id",
                new MapSqlParameterSource("id", r.userId()));
        if (u == null) throw new BizException("员工不存在");
        if (!"ACTIVE".equals(Db.str(u, "status")))
            throw new BizException("该账号当前状态（" + ("RESIGNED".equals(Db.str(u, "status")) ? "已离职" : "已禁用") + "）不可录入数据");

        String mode = "MANUAL".equals(r.mode()) ? "MANUAL" : "OVERTIME";
        String dayType = holidays.dayType(d);
        double ratio = holidays.ratio(r.date(), cfg.num("leave.ratio.workday", 0.5), cfg.num("leave.ratio.rest", 1));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("userId", r.userId());
        out.put("date", d);
        out.put("dayType", dayType);
        out.put("holidayName", holidays.holidayName(d));
        out.put("mode", mode);
        out.put("remark", r.remark());

        if ("MANUAL".equals(mode)) {
            if (r.convertedHours() == null || r.convertedHours() <= 0)
                throw new BizException("「其他转休」需手工填写折算时长（大于 0）");
            out.put("start", null);
            out.put("end", null);
            out.put("clock", null);
            out.put("crossDay", 0);
            out.put("rawHours", 0);
            out.put("ratio", null);
            out.put("converted", BalanceService.round(r.convertedHours()));
            return out;
        }

        RuleService.Span sp = rule.overtimeSpan(r.start(), r.end(), r.date());
        if (!sp.ok()) throw new BizException(sp.err());
        if (r.clock() != null && !r.clock().isBlank() && RuleService.tmin(r.clock()) == Integer.MIN_VALUE)
            throw new BizException("打卡时间格式不正确");

        out.put("start", LocalTime.parse(pad(r.start())));
        out.put("end", LocalTime.parse(pad(r.end())));
        out.put("clock", r.clock() == null || r.clock().isBlank() ? null : LocalTime.parse(pad(r.clock())));
        out.put("crossDay", sp.cross() ? 1 : 0);
        out.put("rawHours", BalanceService.round(sp.hours()));
        out.put("ratio", ratio);
        out.put("converted", BalanceService.round(sp.hours() * ratio));
        out.put("spanNote", rule.crossNote(sp, r.end(), r.date()));
        return out;
    }

    @Transactional
    public Map<String, Object> create(OtReq r, String source) {
        Map<String, Object> v = prepare(r);
        checkDuplicate((Long) v.get("userId"), ((LocalDate) v.get("date")).toString(), v.get("start"));
        String bizNo = nextBizNo((LocalDate) v.get("date"), "OT");
        Long id = insertRow(v, bizNo, source == null ? "ADMIN" : source, r.appealId());
        balance.append((Long) v.get("userId"), "EARN", (Double) v.get("converted"), "OT", bizNo, id,
                (String) v.get("remark"));
        logs.audit("加班记录", "CREATE", bizNo, null, rowSnapshot(id));
        return get(id);
    }

    @Transactional
    public List<Map<String, Object>> createBatch(List<OtReq> list, String source) {
        if (list == null || list.isEmpty()) throw new BizException("请至少填写一条加班记录");
        if (list.size() > MAX_BATCH) throw new BizException("一次最多提交 " + MAX_BATCH + " 条加班记录");
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (isEmptyRow(list.get(i))) continue;
            try {
                out.add(create(list.get(i), source));
            } catch (BizException e) {
                throw new BizException("第 " + (i + 1) + " 条：" + e.getMessage());
            }
        }
        if (out.isEmpty()) throw new BizException("请至少填写一条加班记录");
        return out;
    }

    @Transactional
    public Map<String, Object> update(long id, OtReq r) {
        Map<String, Object> old = get(id);
        if ("VOID".equals(Db.str(old, "status"))) throw new BizException("已作废记录不可修改，请先还原");
        Map<String, Object> before = rowSnapshot(id);
        Map<String, Object> v = prepare(r);
        checkDuplicateExcept((Long) v.get("userId"), ((LocalDate) v.get("date")).toString(), v.get("start"), id);
        db.update("""
            UPDATE overtime_records SET user_id = :uid, overtime_date = :d, day_type = :dt, holiday_name = :hn,
                   start_time = :st, end_time = :en, cross_day = :cd, clock_time = :ck,
                   raw_hours = :raw, ratio = :ratio, converted_hours = :conv, mode = :mode, remark = :rm,
                   dedupe_key = :dk
            WHERE id = :id
            """, params(v).addValue("id", id).addValue("dk", dedupeKey((Long) v.get("userId"),
                ((LocalDate) v.get("date")).toString(), v.get("start"))));
        double delta = BalanceService.round((Double) v.get("converted") - Db.num(old, "convertedHours"));
        balance.append((Long) v.get("userId"), "ADJUST", delta, "OT", Db.str(old, "bizNo"), id,
                "修改记录（折算 " + Db.num(old, "convertedHours") + " → " + v.get("converted") + "）");
        logs.audit("加班记录", "UPDATE", Db.str(old, "bizNo"), before, rowSnapshot(id));
        return get(id);
    }

    @Transactional
    public void voidRecord(long id, String reason) {
        Map<String, Object> r = get(id);
        if ("VOID".equals(Db.str(r, "status"))) throw new BizException("该记录已是作废状态");
        if (reason == null || reason.isBlank()) throw new BizException("请填写作废原因");
        db.update("""
            UPDATE overtime_records SET status = 'VOID', void_at = NOW(), void_by = :by,
                   void_reason = :rs, dedupe_key = NULL WHERE id = :id
            """, new MapSqlParameterSource("by", Ctx.get().id()).addValue("rs", reason).addValue("id", id));
        balance.append(Db.lng(r, "userId"), "ADJUST", -Db.num(r, "convertedHours"), "OT",
                Db.str(r, "bizNo"), id, "作废：" + reason);
        logs.audit("加班记录", "VOID", Db.str(r, "bizNo"), rowSnapshot(id), Map.of("status", "已作废", "reason", reason));
    }

    @Transactional
    public void restore(long id, String reason) {
        Map<String, Object> r = get(id);
        if (!"VOID".equals(Db.str(r, "status"))) throw new BizException("该记录未作废，无需还原");
        if (reason == null || reason.isBlank()) throw new BizException("请填写还原原因");
        String key = dedupeKey(Db.lng(r, "userId"), Db.str(r, "overtimeDate"), r.get("startTime"));
        if (key != null) {
            long dup = db.count("SELECT COUNT(*) FROM overtime_records WHERE dedupe_key = :k AND id <> :id",
                    new MapSqlParameterSource("k", key).addValue("id", id));
            if (dup > 0) throw new BizException("同员工同日同起始时间的正常记录已存在，无法还原");
        }
        db.update("""
            UPDATE overtime_records SET status = 'NORMAL', void_at = NULL, void_by = NULL, void_reason = NULL,
                   restored_at = NOW(), restored_by = :by, restore_reason = :rs, dedupe_key = :dk WHERE id = :id
            """, new MapSqlParameterSource("by", Ctx.get().id()).addValue("rs", reason)
                .addValue("dk", key).addValue("id", id));
        balance.append(Db.lng(r, "userId"), "EARN", Db.num(r, "convertedHours"), "OT",
                Db.str(r, "bizNo"), id, "还原：" + reason);
        logs.audit("加班记录", "RESTORE", Db.str(r, "bizNo"), Map.of("status", "已作废"), Map.of("status", "正常", "reason", reason));
    }

    // ---------------- 内部 ----------------
    private void checkDuplicate(Long userId, String date, Object start) {
        checkDuplicateExcept(userId, date, start, null);
    }

    private void checkDuplicateExcept(Long userId, String date, Object start, Long excludeId) {
        if (start == null) return;
        long n = db.count("""
            SELECT COUNT(*) FROM overtime_records
            WHERE user_id = :uid AND overtime_date = :d AND start_time = :st AND status = 'NORMAL'
            """ + (excludeId == null ? "" : " AND id <> :ex"),
                new MapSqlParameterSource("uid", userId).addValue("d", date).addValue("st", start)
                    .addValue("ex", excludeId));
        if (n > 0) throw new BizException("该员工当天同一开始时间已有加班记录，请勿重复录入");
    }

    private String dedupeKey(Long userId, String date, Object start) {
        if (start == null) return null;
        String t = String.valueOf(start);
        if (t.length() > 5) t = t.substring(0, 5);
        return userId + "|" + date + "|" + t;
    }

    private Long insertRow(Map<String, Object> v, String bizNo, String source, Long appealId) {
        return db.insert("""
            INSERT INTO overtime_records
              (biz_no, user_id, overtime_date, day_type, holiday_name, start_time, end_time, cross_day,
               clock_time, raw_hours, ratio, converted_hours, mode, source, status, remark, appeal_id,
               created_by, dedupe_key)
            VALUES (:bn, :uid, :d, :dt, :hn, :st, :en, :cd, :ck, :raw, :ratio, :conv, :mode, :src, 'NORMAL',
                    :rm, :apid, :by, :dk)
            """, params(v).addValue("bn", bizNo).addValue("src", source).addValue("apid", appealId)
                .addValue("by", Ctx.get().id())
                .addValue("dk", dedupeKey((Long) v.get("userId"), ((LocalDate) v.get("date")).toString(), v.get("start"))));
    }

    private MapSqlParameterSource params(Map<String, Object> v) {
        return new MapSqlParameterSource()
                .addValue("uid", v.get("userId"))
                .addValue("d", v.get("date"))
                .addValue("dt", v.get("dayType"))
                .addValue("hn", v.get("holidayName"))
                .addValue("st", v.get("start"))
                .addValue("en", v.get("end"))
                .addValue("cd", v.get("crossDay"))
                .addValue("ck", v.get("clock"))
                .addValue("raw", v.get("rawHours"))
                .addValue("ratio", v.get("ratio"))
                .addValue("conv", v.get("converted"))
                .addValue("mode", v.get("mode"))
                .addValue("rm", v.get("remark"));
    }

    private Map<String, Object> rowSnapshot(long id) {
        Map<String, Object> r = db.one("""
            SELECT user_id, overtime_date, day_type, start_time, end_time, clock_time,
                   raw_hours, ratio, converted_hours, mode, status, remark
            FROM overtime_records WHERE id = :id
            """, new MapSqlParameterSource("id", id));
        return r;
    }

    public String nextBizNo(LocalDate date, String prefix) {
        String p = prefix + date.toString().replace("-", "");
        Map<String, Object> m = db.one("SELECT MAX(biz_no) AS mx FROM overtime_records WHERE biz_no LIKE :p",
                new MapSqlParameterSource("p", p + "%"));
        return p + seq(Db.str(m, "mx"), p);
    }

    public static String seq(String max, String prefix) {
        int n = 1;
        if (max != null && max.length() > prefix.length()) {
            try { n = Integer.parseInt(max.substring(prefix.length())) + 1; } catch (Exception ignored) {}
        }
        return String.format("%02d", n);
    }

    private static boolean isEmptyRow(OtReq r) {
        return r.userId() == null && (r.date() == null || r.date().isBlank())
                && (r.start() == null || r.start().isBlank());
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
