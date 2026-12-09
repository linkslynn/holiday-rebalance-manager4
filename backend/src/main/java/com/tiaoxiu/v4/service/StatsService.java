package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/** 首页 / 统计分析 / 调休总览 的口径实现。 */
@Service
public class StatsService {
    private final Db db;
    private final BalanceService balance;

    public StatsService(Db db, BalanceService balance) {
        this.db = db;
        this.balance = balance;
    }

    /** 参与统计的人：持 EMPLOYEE 角色且未离职。 */
    private static final String SCOPE = """
            FROM users u
            JOIN user_roles ur ON ur.user_id = u.id
            JOIN roles r ON r.id = ur.role_id AND r.code = 'EMPLOYEE'
            WHERE u.status = 'ACTIVE'
            """;

    public Map<String, Object> overview(Integer year, String range) {
        return overview(year, range, null, null);
    }

    /** posRange / trendRange 为空时沿用 range，实现两张图各自独立切换。 */
    public Map<String, Object> overview(Integer year, String range, String posRange, String trendRange) {
        int y = year == null ? LocalDate.now().getYear() : year;
        LocalDate from, to;
        if ("3m".equals(range)) { to = LocalDate.now(); from = to.minusMonths(3); }
        else if ("6m".equals(range)) { to = LocalDate.now(); from = to.minusMonths(6); }
        else { from = LocalDate.of(y, 1, 1); to = LocalDate.of(y, 12, 31); }

        Map<String, Object> totals = db.one("""
            SELECT
              (SELECT IFNULL(SUM(o.converted_hours), 0) FROM overtime_records o
                 JOIN users u ON u.id = o.user_id
                WHERE o.status = 'NORMAL' AND u.status = 'ACTIVE') AS earned,
              (SELECT IFNULL(SUM(l.hours), 0) FROM leave_records l
                 JOIN users u ON u.id = l.user_id
                WHERE l.status = 'NORMAL' AND u.status = 'ACTIVE') AS used,
              (SELECT COUNT(DISTINCT u.id) """ + SCOPE + """
              ) AS staffCount
            """, null);

        double earned = Db.num(totals, "earned");
        double used = Db.num(totals, "used");
        double bal = BalanceService.round(earned - used);

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("earned", BalanceService.round(earned));
        m.put("used", BalanceService.round(used));
        m.put("balance", bal);
        m.put("staffCount", Db.lng(totals, "staffCount"));
        m.put("balancePct", earned <= 0 ? 0 : Math.round(bal / earned * 1000) / 10.0);
        m.put("usedPct", earned <= 0 ? 0 : Math.round(used / earned * 1000) / 10.0);
        m.put("rangeFrom", from.toString());
        m.put("rangeTo", to.toString());
        String pr = (posRange == null || posRange.isBlank()) ? range : posRange;
        LocalDate[] prg = rangeOf(pr, y);
        m.put("positionDist", positionDist(prg[0], prg[1]));
        m.put("topBalance", topBalance(5));
        String tr = (trendRange == null || trendRange.isBlank()) ? range : trendRange;
        int trendMonths = "3m".equals(tr) ? 3 : ("6m".equals(tr) ? 6 : 12);
        m.put("monthly", monthlyTrend(trendMonths));
        m.put("lastMonth", lastMonth());
        m.put("highWater", highWater());
        return m;
    }

    /** 岗位加班分布：区间内折算后合计，并带成员明细（前端悬停展示）。 */
    public List<Map<String, Object>> positionDist(LocalDate from, LocalDate to) {
        List<Map<String, Object>> rows = db.list("""
            SELECT u.position, SUM(o.converted_hours) AS hours, SUM(o.raw_hours) AS rawHours, COUNT(*) AS cnt
            FROM overtime_records o JOIN users u ON u.id = o.user_id
            WHERE o.status = 'NORMAL' AND o.overtime_date BETWEEN :from AND :to
              AND u.status = 'ACTIVE'
            GROUP BY u.position ORDER BY hours DESC
            """, new MapSqlParameterSource("from", from).addValue("to", to));
        for (Map<String, Object> r : rows) {
            r.put("members", db.list("""
                SELECT u.name, SUM(o.converted_hours) AS hours
                FROM overtime_records o JOIN users u ON u.id = o.user_id
                WHERE o.status = 'NORMAL' AND o.overtime_date BETWEEN :from AND :to
                  AND u.status = 'ACTIVE' AND u.position = :pos
                GROUP BY u.id, u.name ORDER BY hours DESC
                """, new MapSqlParameterSource("from", from).addValue("to", to)
                    .addValue("pos", Db.str(r, "position"))));
        }
        return rows;
    }

    public List<Map<String, Object>> topBalance(int n) {
        return db.list("""
            SELECT u.id, u.name, u.department, u.position,
                   IFNULL(o.earned, 0) - IFNULL(l.used, 0) AS balance
            FROM users u
            JOIN user_roles ur ON ur.user_id = u.id
            JOIN roles r ON r.id = ur.role_id AND r.code = 'EMPLOYEE'
            LEFT JOIN (SELECT user_id, SUM(converted_hours) earned FROM overtime_records
                        WHERE status = 'NORMAL' GROUP BY user_id) o ON o.user_id = u.id
            LEFT JOIN (SELECT user_id, SUM(hours) used FROM leave_records
                        WHERE status = 'NORMAL' GROUP BY user_id) l ON l.user_id = u.id
            WHERE u.status = 'ACTIVE'
            ORDER BY balance DESC LIMIT :n
            """, new MapSqlParameterSource("n", n));
    }

    /** 全部门近 12 个月趋势：加班折算 vs 调休消耗。 */
    public List<Map<String, Object>> monthlyTrend(int months) {
        List<Map<String, Object>> ot = db.list("""
            SELECT DATE_FORMAT(overtime_date, '%Y-%m') ym, SUM(converted_hours) v, SUM(raw_hours) raw
            FROM overtime_records WHERE status = 'NORMAL'
            GROUP BY ym ORDER BY ym
            """, null);
        List<Map<String, Object>> lv = db.list("""
            SELECT DATE_FORMAT(use_date, '%Y-%m') ym, SUM(hours) v
            FROM leave_records WHERE status = 'NORMAL'
            GROUP BY ym ORDER BY ym
            """, null);
        Map<String, Double> om = new HashMap<>(), lm = new HashMap<>(), rm = new HashMap<>();
        ot.forEach(r -> { om.put(Db.str(r, "ym"), Db.num(r, "v")); rm.put(Db.str(r, "ym"), Db.num(r, "raw")); });
        lv.forEach(r -> lm.put(Db.str(r, "ym"), Db.num(r, "v")));

        YearMonth now = YearMonth.now();
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = months - 1; i >= 0; i--) {
            YearMonth ym = now.minusMonths(i);
            String key = ym.toString();
            out.add(Map.of("month", key, "label", ym.getMonthValue() + "月",
                    "ot", BalanceService.round(om.getOrDefault(key, 0.0)),
                    "raw", BalanceService.round(rm.getOrDefault(key, 0.0)),
                    "lv", BalanceService.round(lm.getOrDefault(key, 0.0))));
        }
        return out;
    }

    /** 上月：加班（折算后）与调休消耗，含可下钻明细。 */
    public Map<String, Object> lastMonth() {
        YearMonth lm = YearMonth.now().minusMonths(1);
        LocalDate from = lm.atDay(1), to = lm.atEndOfMonth();
        Map<String, Object> ot = db.one("""
            SELECT IFNULL(SUM(o.converted_hours), 0) AS hours, IFNULL(SUM(o.raw_hours), 0) AS rawHours,
                   COUNT(DISTINCT o.user_id) AS people
            FROM overtime_records o JOIN users u ON u.id = o.user_id
            WHERE o.status = 'NORMAL' AND o.overtime_date BETWEEN :from AND :to AND u.status = 'ACTIVE'
            """, new MapSqlParameterSource("from", from).addValue("to", to));
        Map<String, Object> lv = db.one("""
            SELECT IFNULL(SUM(l.hours), 0) AS hours, COUNT(DISTINCT l.user_id) AS people
            FROM leave_records l JOIN users u ON u.id = l.user_id
            WHERE l.status = 'NORMAL' AND l.use_date BETWEEN :from AND :to AND u.status = 'ACTIVE'
            """, new MapSqlParameterSource("from", from).addValue("to", to));

        List<Map<String, Object>> otList = db.list("""
            SELECT u.name, u.department, SUM(o.raw_hours) AS rawHours, SUM(o.converted_hours) AS hours
            FROM overtime_records o JOIN users u ON u.id = o.user_id
            WHERE o.status = 'NORMAL' AND o.overtime_date BETWEEN :from AND :to
            GROUP BY u.id, u.name, u.department ORDER BY hours DESC
            """, new MapSqlParameterSource("from", from).addValue("to", to));
        List<Map<String, Object>> lvList = db.list("""
            SELECT u.name, u.department, SUM(l.hours) AS hours
            FROM leave_records l JOIN users u ON u.id = l.user_id
            WHERE l.status = 'NORMAL' AND l.use_date BETWEEN :from AND :to
            GROUP BY u.id, u.name, u.department ORDER BY hours DESC
            """, new MapSqlParameterSource("from", from).addValue("to", to));

        return Map.of(
                "month", lm.toString(),
                "monthLabel", lm.getYear() + " 年 " + lm.getMonthValue() + " 月",
                "otHours", BalanceService.round(Db.num(ot, "hours")),
                "otRawHours", BalanceService.round(Db.num(ot, "rawHours")),
                "otPeople", Db.lng(ot, "people"),
                "lvHours", BalanceService.round(Db.num(lv, "hours")),
                "lvPeople", Db.lng(lv, "people"),
                "otDetail", otList,
                "lvDetail", lvList);
    }

    /** 高水位：余额最高的一批人（点击电量卡片弹出）。 */
    public List<Map<String, Object>> highWater() {
        return db.list("""
            SELECT u.name, u.department, u.position,
                   IFNULL(o.earned, 0) AS earned, IFNULL(l.used, 0) AS used,
                   IFNULL(o.earned, 0) - IFNULL(l.used, 0) AS balance
            FROM users u
            JOIN user_roles ur ON ur.user_id = u.id
            JOIN roles r ON r.id = ur.role_id AND r.code = 'EMPLOYEE'
            LEFT JOIN (SELECT user_id, SUM(converted_hours) earned FROM overtime_records
                        WHERE status = 'NORMAL' GROUP BY user_id) o ON o.user_id = u.id
            LEFT JOIN (SELECT user_id, SUM(hours) used FROM leave_records
                        WHERE status = 'NORMAL' GROUP BY user_id) l ON l.user_id = u.id
            WHERE u.status = 'ACTIVE' AND IFNULL(o.earned,0) - IFNULL(l.used,0) > 40
            ORDER BY balance DESC
            """, null);
    }

    /** 员工个人概览：我的电量 + 我的趋势 + 我的上月。 */
    public Map<String, Object> myOverview(long uid, String range) {
        Map<String, Object> t = balance.totals(uid);
        double earned = ((Number) t.get("earned")).doubleValue();
        double used = ((Number) t.get("used")).doubleValue();
        double bal = ((Number) t.get("balance")).doubleValue();

        List<Map<String, Object>> ot = db.list("""
            SELECT DATE_FORMAT(overtime_date, '%Y-%m') ym, SUM(converted_hours) v, SUM(raw_hours) raw
            FROM overtime_records WHERE user_id = :uid AND status = 'NORMAL' GROUP BY ym
            """, new MapSqlParameterSource("uid", uid));
        List<Map<String, Object>> lv = db.list("""
            SELECT DATE_FORMAT(use_date, '%Y-%m') ym, SUM(hours) v
            FROM leave_records WHERE user_id = :uid AND status = 'NORMAL' GROUP BY ym
            """, new MapSqlParameterSource("uid", uid));
        Map<String, Double> om = new HashMap<>(), lm = new HashMap<>(), rm = new HashMap<>();
        ot.forEach(r -> { om.put(Db.str(r, "ym"), Db.num(r, "v")); rm.put(Db.str(r, "ym"), Db.num(r, "raw")); });
        lv.forEach(r -> lm.put(Db.str(r, "ym"), Db.num(r, "v")));

        int months = "3m".equals(range) ? 3 : "6m".equals(range) ? 6 : 12;
        YearMonth now = YearMonth.now();
        List<Map<String, Object>> trend = new ArrayList<>();
        for (int i = months - 1; i >= 0; i--) {
            YearMonth ym = now.minusMonths(i);
            String key = ym.toString();
            trend.add(Map.of("month", key, "label", ym.getMonthValue() + "月",
                    "ot", BalanceService.round(om.getOrDefault(key, 0.0)),
                    "raw", BalanceService.round(rm.getOrDefault(key, 0.0)),
                    "lv", BalanceService.round(lm.getOrDefault(key, 0.0))));
        }

        YearMonth last = now.minusMonths(1);
        Map<String, Object> lastOt = db.one("""
            SELECT IFNULL(SUM(converted_hours), 0) v FROM overtime_records
            WHERE user_id = :uid AND status = 'NORMAL'
              AND DATE_FORMAT(overtime_date, '%Y-%m') = :ym
            """, new MapSqlParameterSource("uid", uid).addValue("ym", last.toString()));
        Map<String, Object> lastLv = db.one("""
            SELECT IFNULL(SUM(hours), 0) v FROM leave_records
            WHERE user_id = :uid AND status = 'NORMAL'
              AND DATE_FORMAT(use_date, '%Y-%m') = :ym
            """, new MapSqlParameterSource("uid", uid).addValue("ym", last.toString()));

        return Map.of(
                "earned", BalanceService.round(earned),
                "used", BalanceService.round(used),
                "balance", BalanceService.round(bal),
                "balancePct", earned <= 0 ? 0 : Math.round(bal / earned * 1000) / 10.0,
                "trend", trend,
                "lastMonthLabel", last.getYear() + " 年 " + last.getMonthValue() + " 月",
                "lastMonthOt", BalanceService.round(Db.num(lastOt, "v")),
                "lastMonthLv", BalanceService.round(Db.num(lastLv, "v")));
    }

    /** 待办计数：审批中心徽标用。 */
    public Map<String, Object> pendingCounts() {
        Long ot = db.count("SELECT COUNT(*) FROM overtime_records WHERE 1=0", null);
        long ap = db.count("SELECT COUNT(*) FROM appeals WHERE status = 'PENDING'", null);
        long dp = db.count("SELECT COUNT(*) FROM disputes WHERE status = 'PENDING'", null);
        return Map.of("appeals", ap, "disputes", dp, "total", ap + dp);
    }

    public Map<String, Object> myPending() {
        long uid = Ctx.get().id();
        long ap = db.count("SELECT COUNT(*) FROM appeals WHERE user_id = :uid AND status = 'PENDING'",
                new MapSqlParameterSource("uid", uid));
        long dp = db.count("SELECT COUNT(*) FROM disputes WHERE user_id = :uid AND status = 'PENDING'",
                new MapSqlParameterSource("uid", uid));
        return Map.of("appeals", ap, "disputes", dp, "total", ap + dp);
    }

    /** 区间代码 → [起, 止]：year=本年度，6m=近6月，3m=近3月。 */
    private LocalDate[] rangeOf(String code, int year) {
        LocalDate now = LocalDate.now();
        if ("3m".equals(code)) return new LocalDate[]{now.minusMonths(3), now};
        if ("6m".equals(code)) return new LocalDate[]{now.minusMonths(6), now};
        return new LocalDate[]{LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)};
    }
}
