package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.Db;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/**
 * 日历变更后的历史数据重算。
 * 口径：日历是唯一事实源，改了就重算受影响日期的加班记录与余额流水，不做冻结。
 */
@Service
public class CalendarRecalcService {
    private final Db db;
    private final HolidayService holidays;
    private final RuleService rule;
    private final ConfigService cfg;
    private final BalanceService balance;

    public CalendarRecalcService(Db db, HolidayService holidays, RuleService rule, ConfigService cfg,
                                 BalanceService balance) {
        this.db = db;
        this.holidays = holidays;
        this.rule = rule;
        this.cfg = cfg;
        this.balance = balance;
    }

    private double round(double v) { return Math.round(v * 100) / 100.0; }

    /** 变更前预检：告诉管理员会影响多少条记录、余额怎么变。 */
    public Map<String, Object> preview(LocalDate date, String newType) {
        List<Map<String, Object>> recs = db.list("""
            SELECT id, user_id, CAST(start_time AS CHAR) AS start_time, CAST(end_time AS CHAR) AS end_time, calc_mode, day_type, ratio, converted_hours, status
            FROM overtime_records WHERE overtime_date = :d
            """, new MapSqlParameterSource("d", date));

        double workdayRatio = cfg.num("leave.ratio.workday", 0.5);
        double restRatio = cfg.num("leave.ratio.rest", 1);
        double newRatio = ("WORKDAY".equals(newType) || "MAKEUP".equals(newType)) ? workdayRatio : restRatio;

        int normal = 0, changed = 0;
        Set<Object> users = new LinkedHashSet<>();
        double deltaTotal = 0;
        List<Map<String, Object>> details = new ArrayList<>();

        for (Map<String, Object> r : recs) {
            String st = Db.str(r, "status");
            if (!"NORMAL".equals(st)) continue;
            normal++;
            users.add(Db.lng(r, "userId"));

            String start = Db.str(r, "startTime");
            String end = Db.str(r, "endTime");
            String mode = Db.str(r, "calcMode");
            RuleService.Span sp = rule.overtimeSpan(start, end, date.toString(),
                    mode == null ? "AUTO" : mode);
            double oldConverted = Db.num(r, "convertedHours");
            double newConverted = round(sp.hours() * newRatio);
            double delta = round(newConverted - oldConverted);
            if (Math.abs(delta) > 0.001) {
                changed++;
                deltaTotal += delta;
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("recordId", Db.lng(r, "id"));
                d.put("userId", Db.lng(r, "userId"));
                d.put("oldDayType", Db.str(r, "dayType"));
                d.put("oldHours", oldConverted);
                d.put("newHours", newConverted);
                d.put("delta", delta);
                details.add(d);
            }
        }

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", date.toString());
        m.put("newType", newType);
        m.put("recordCount", recs.size());
        m.put("normalCount", normal);
        m.put("changedCount", changed);
        m.put("userCount", users.size());
        m.put("balanceDelta", round(deltaTotal));
        m.put("details", details.size() > 20 ? details.subList(0, 20) : details);
        return m;
    }

    /** 按日期重算：更新日类型、系数、折算时长，并同步余额流水金额。 */
    @Transactional
    public Map<String, Object> recalc(LocalDate date) {
        String type = holidays.dayType(date);   // 调用方需先 invalidate 缓存
        double workdayRatio = cfg.num("leave.ratio.workday", 0.5);
        double restRatio = cfg.num("leave.ratio.rest", 1);
        double ratio = ("WORKDAY".equals(type) || "MAKEUP".equals(type)) ? workdayRatio : restRatio;

        List<Map<String, Object>> recs = db.list("""
            SELECT id, CAST(start_time AS CHAR) AS start_time, CAST(end_time AS CHAR) AS end_time, calc_mode, converted_hours
            FROM overtime_records WHERE overtime_date = :d AND status = 'NORMAL'
            """, new MapSqlParameterSource("d", date));

        int updated = 0;
        double deltaTotal = 0;
        Map<Long, Double> userDelta = new LinkedHashMap<>();
        for (Map<String, Object> r : recs) {
            long id = Db.lng(r, "id");
            String mode = Db.str(r, "calcMode");
            RuleService.Span sp = rule.overtimeSpan(Db.str(r, "startTime"), Db.str(r, "endTime"),
                    date.toString(), mode == null ? "AUTO" : mode);
            double converted = round(sp.hours() * ratio);
            double old = Db.num(r, "convertedHours");
            if (Math.abs(converted - old) < 0.001
                    && Objects.equals(type, null) == false
                    && Math.abs(ratio - Db.num(r, "ratio")) < 0.0001) {
                // 仅日类型不同也更新，保证展示一致
            }
            db.update("""
                UPDATE overtime_records
                   SET day_type = :t, ratio = :rt, raw_hours = :raw, deducted_hours = :ded, converted_hours = :cv
                 WHERE id = :id
                """, new MapSqlParameterSource("t", type).addValue("rt", ratio)
                    .addValue("raw", round(sp.rawHours())).addValue("ded", round(sp.deducted()))
                    .addValue("cv", converted).addValue("id", id));
            // 余额流水同步（若有对应 EARN 行）
            db.update("""
                UPDATE balance_logs SET amount = :amt
                 WHERE ref_type = 'OT' AND ref_id = :id
                """, new MapSqlParameterSource("amt", converted).addValue("id", id));
            if (Math.abs(converted - old) > 0.001) {
                double delta = converted - old;
                deltaTotal += delta;
                updated++;
                long uid = -1;
                // 该记录属于谁：用于补一条“重算校正”流水，保证最新流水与实时余额一致
                Map<String, Object> owner = db.one("SELECT user_id AS uid FROM overtime_records WHERE id = :id",
                        new MapSqlParameterSource("id", id));
                if (owner != null) {
                    uid = Db.lng(owner, "uid");
                    userDelta.merge(uid, delta, Double::sum);
                }
            }
        }

        for (Map.Entry<Long, Double> e : userDelta.entrySet()) {
            if (Math.abs(e.getValue()) > 0.001)
                balance.append(e.getKey(), "ADJUST", round(e.getValue()), "OT", "CAL", null, "日历重算校正");
        }

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", date.toString());
        m.put("dayType", type);
        m.put("scanned", recs.size());
        m.put("changed", updated);
        m.put("balanceDelta", round(deltaTotal));
        return m;
    }

    /** 批量重算（导入日历后一次性对齐）。 */
    @Transactional
    public Map<String, Object> recalcRange(LocalDate from, LocalDate to) {
        List<Map<String, Object>> dates = db.list("""
            SELECT DISTINCT overtime_date AS d FROM overtime_records
             WHERE overtime_date BETWEEN :f AND :t
            """, new MapSqlParameterSource("f", from).addValue("t", to));
        int days = 0, changed = 0;
        double delta = 0;
        for (Map<String, Object> row : dates) {
            LocalDate d = LocalDate.parse(Db.str(row, "d"));
            Map<String, Object> r = recalc(d);
            days++;
            changed += ((Number) r.get("changed")).intValue();
            delta += ((Number) r.get("balanceDelta")).doubleValue();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("days", days);
        m.put("changed", changed);
        m.put("balanceDelta", round(delta));
        return m;
    }
}
