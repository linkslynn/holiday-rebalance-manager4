package com.tiaoxiu.v4.service;

import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 时段规则引擎：与 v4.33 原型 spanInfo / lvSpanError 完全同口径实现。
 * 一条记录是否成立，只由这里判定；前端同规则做即时拦截，后端做最终校验。
 */
@Service
public class RuleService {
    private final ConfigService cfg;
    private final HolidayService holidays;

    public RuleService(ConfigService cfg, HolidayService holidays) {
        this.cfg = cfg;
        this.holidays = holidays;
    }

    public record Span(String err, double hours, boolean cross) {
        public boolean ok() { return err == null || err.isEmpty(); }
    }

    public static int tmin(String v) {
        if (v == null) return Integer.MIN_VALUE;
        String[] p = v.split(":");
        if (p.length < 2 || p[0].isBlank() || p[1].isBlank()) return Integer.MIN_VALUE;
        try {
            return Integer.parseInt(p[0].trim()) * 60 + Integer.parseInt(p[1].trim());
        } catch (NumberFormatException e) {
            return Integer.MIN_VALUE;
        }
    }

    public static String label(int a, int b) {
        return String.format("%02d:%02d-%02d:%02d", a / 60, a % 60, b / 60, b % 60);
    }

    /** 加班时段：跨零点按次日连续计算，整段归属开始日，不拆不重判。 */
    public Span overtimeSpan(String start, String end, String date) {
        int s = tmin(start), e = tmin(end);
        if (s == Integer.MIN_VALUE || e == Integer.MIN_VALUE)
            return new Span("请填写完整的开始与结束时间", 0, false);
        if (s == e) return new Span("开始时间不能与结束时间相同", 0, false);

        for (int[] r : cfg.ranges("overtime.ban.json")) {
            if (s < r[1] && e > r[0])
                return new Span("该时段与员工休息时间 " + label(r[0], r[1]) + " 重叠，休息时间不可申请加班", 0, false);
        }
        int mins = e - s;
        boolean cross = mins < 0;
        if (cross) mins += 1440;
        double hours = mins / 60.0;
        boolean rest = holidays.isRest(date);
        double min = rest ? cfg.num("overtime.min.restday", 3) : cfg.num("overtime.min.workday", 2);
        if (hours < min) {
            return new Span((rest ? "周末／节假日" : "工作日") + "加班满 " + trim(min) + " 小时才计入，当前整段仅 "
                    + trim(hours) + " 小时，校验不通过", hours, cross);
        }
        return new Span("", hours, cross);
    }

    public String crossNote(Span sp, String end, String date) {
        if (!sp.cross() || !sp.ok()) return "";
        return "已识别为跨午夜加班：结束时间按次日 " + end + " 计算，整段 " + trim(sp.hours())
                + " 小时全部归属到 " + date + "（开始日），按当日系数折算；不拆分到次日，也不按次日规则重新判定。";
    }

    /** 调休时段：0:00-9:00、12:30-14:00、18:00-24:00 不可申请。 */
    public String leaveSpanError(String start, String end) {
        int s = tmin(start), e = tmin(end);
        if (s == Integer.MIN_VALUE || e == Integer.MIN_VALUE) return "请填写完整的调休时段";
        if (s >= e) return "开始时间不能大于或等于结束时间";
        for (int[] r : cfg.ranges("leave.ban.json")) {
            if (s < r[1] && e > r[0])
                return "调休时段不能落在 " + label(r[0], r[1]) + " 区间（该时段不可申请调休）";
        }
        return "";
    }

    /** 工作日加班起算提示（不硬拦截，仅提示）。 */
    public String workdayHint(String date, String start) {
        if (holidays.isRest(date)) return "";
        int s = tmin(start);
        if (s == Integer.MIN_VALUE) return "";
        return s < 18 * 60 + 30
                ? "提示：工作日加班自正常下班后半小时起算（如下班 18:00，则 18:30 起计算），请确认开始时间是否按要求填写。"
                : "";
    }

    private static String trim(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9) return String.valueOf((long) v);
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    public List<int[]> overtimeBan() { return cfg.ranges("overtime.ban.json"); }
    public List<int[]> leaveBan() { return cfg.ranges("leave.ban.json"); }
}
