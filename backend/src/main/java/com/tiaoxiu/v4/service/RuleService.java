package com.tiaoxiu.v4.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 时段规则引擎（v1.01 起支持两种计算模式）。
 *
 * AUTO（自动，默认）：
 *   加班 —— 整段时长扣除与休息时段（12:30-14:00、18:00-18:30）重叠的部分；
 *   调休 —— 整段时长扣除午休（12:30-14:00），用于"按小时使用调休"的场景（9:00-18:00 = 7.5h）。
 * STANDARD（标准）：
 *   不扣除，按区间总时长计算；因涉及"休息时间未休息仍在岗"，业务层强制备注必填。
 *
 * 两种模式共同约束：
 *   加班 02:00-08:00 仍为不可申请时段；调休 0:00-9:00 与 18:00-24:00 仍为不可申请时段；
 *   跨零点按次日连续计算，整段归属开始日。
 */
@Service
public class RuleService {
    private final ConfigService cfg;
    private final HolidayService holidays;

    public RuleService(ConfigService cfg, HolidayService holidays) {
        this.cfg = cfg;
        this.holidays = holidays;
    }

    /** hours = 生效时长；rawHours = 区间总时长；deducted = 被扣除的休息时长。 */
    public record Span(String err, double hours, double rawHours, double deducted, boolean cross) {
        public boolean ok() { return err == null || err.isEmpty(); }
        public static Span error(String msg) { return new Span(msg, 0, 0, 0, false); }
    }

    public static final String AUTO = "AUTO";
    public static final String STANDARD = "STANDARD";

    /** 默认值（配置缺失时兜底）：加班可扣除休息时段。 */
    private static final int[][] OT_REST_DEF = {{750, 840}, {1080, 1110}};
    /** 默认值：调休可扣除休息时段。 */
    private static final int[][] LV_REST_DEF = {{750, 840}};
    /** 默认值：加班不可申请时段 02:00-08:00。 */
    private static final int[][] OT_BLOCK_DEF = {{120, 480}};
    /** 默认值：调休不可申请时段 0:00-9:00、18:00-24:00。 */
    private static final int[][] LV_BLOCK_DEF = {{0, 540}, {1080, 1440}};

    /** 加班禁用时段：优先读 system_config.overtime.ban.json，改动即时生效。 */
    private int[][] otBlock() {
        List<int[]> all = cfg.ranges("overtime.ban.json");
        if (all.isEmpty()) return OT_BLOCK_DEF;
        List<int[]> out = new ArrayList<>();
        for (int[] r : all) if (r[1] <= 540) out.add(r);      // 仅凌晨段（09:00 前）视为不可申请
        return out.isEmpty() ? OT_BLOCK_DEF : out.toArray(new int[0][]);
    }
    /** 加班可扣除休息时段：取禁用时段中落在 09:00-23:00 且非凌晨的部分。 */
    private int[][] otRest() {
        List<int[]> all = cfg.ranges("overtime.ban.json");
        if (all.isEmpty()) return OT_REST_DEF;
        List<int[]> out = new ArrayList<>();
        for (int[] r : all) if (r[0] >= 540 && r[1] <= 1440) out.add(r);   // 09:00 之后、当日之内
        return out.isEmpty() ? OT_REST_DEF : out.toArray(new int[0][]);
    }
    /** 调休禁用时段。 */
    private int[][] lvBlock() {
        List<int[]> all = cfg.ranges("leave.ban.json");
        if (all.isEmpty()) return LV_BLOCK_DEF;
        List<int[]> out = new ArrayList<>();
        for (int[] r : all) if (!(r[0] >= 720 && r[1] <= 900)) out.add(r);   // 午休段用于扣除，不作禁止
        return out.isEmpty() ? LV_BLOCK_DEF : out.toArray(new int[0][]);
    }
    /** 调休可扣除休息时段：禁用时段中位于 12:00-14:00 的部分（默认午休）。 */
    private int[][] lvRest() {
        List<int[]> all = cfg.ranges("leave.ban.json");
        if (all.isEmpty()) return LV_REST_DEF;
        List<int[]> out = new ArrayList<>();
        for (int[] r : all) if (r[0] >= 720 && r[1] <= 900) out.add(r);
        return out.isEmpty() ? LV_REST_DEF : out.toArray(new int[0][]);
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

    /** 开始/结束时间是否落在 30 分钟刻度上。 */
    public static boolean halfHour(String v) {
        int m = tmin(v);
        return m != Integer.MIN_VALUE && m % 30 == 0;
    }

    public static String label(int a, int b) {
        return String.format("%02d:%02d-%02d:%02d", a / 60, a % 60, b / 60, b % 60);
    }

    /** 把区间展开成绝对分钟：[start, end]，end 可能 > 1440（跨零点）。 */
    private static int[] toSpan(String start, String end) {
        int s = tmin(start), e = tmin(end);
        if (s == Integer.MIN_VALUE || e == Integer.MIN_VALUE) return null;
        if (e <= s) e += 1440;
        return new int[]{s, e};
    }

    /** 区间与若干休息段的重叠分钟数（支持跨零点，最多跨两天）。 */
    private static int overlapMinutes(int s, int e, int[][] rests) {
        int sum = 0;
        for (int day = 0; day <= 1; day++) {
            int off = day * 1440;
            for (int[] r : rests) {
                sum += Math.max(0, Math.min(e, r[1] + off) - Math.max(s, r[0] + off));
            }
        }
        return sum;
    }

    private static boolean overlaps(int s, int e, int a, int b) {
        return s < b && e > a;
    }

    // ---------------- 加班 ----------------
    public Span overtimeSpan(String start, String end, String date) {
        return overtimeSpan(start, end, date, AUTO);
    }

    public Span overtimeSpan(String start, String end, String date, String mode) {
        int[] se = toSpan(start, end);
        if (se == null) return Span.error("请填写完整的开始与结束时间");
        int s = se[0], e = se[1];
        if (s == e) return Span.error("开始时间不能与结束时间相同");

        for (int off = 0; off <= 1440; off += 1440) {
            for (int[] blk : otBlock())
                if (overlaps(s, e, blk[0] + off, blk[1] + off))
                    return Span.error("该时段与 " + label(blk[0], blk[1]) + " 重叠，该时段不可申请加班");
        }

        // 工作日 / 补班日（折算系数 0.5）：09:00-18:00 是正常上班时段，不算加班
        String dayType = holidays.dayType(java.time.LocalDate.parse(date));
        boolean workdayLike = "WORKDAY".equals(dayType) || "MAKEUP".equals(dayType);
        if (workdayLike && overlaps(s, e, 540, 1080)) {
            return Span.error("当天是" + ("MAKEUP".equals(dayType) ? "补班日" : "工作日")
                    + "，09:00-18:00 为正常上班时段不计入加班；加班请从 18:30 之后开始（跨天可延至次日）");
        }

        boolean standard = STANDARD.equalsIgnoreCase(mode);
        int rawMin = e - s;
        int deducted = standard ? 0 : overlapMinutes(s, e, otRest());
        int effMin = rawMin - deducted;
        if (effMin <= 0) return Span.error("扣除休息时段后无可计入时长，请调整时段或改用标准模式");

        double hours = round(effMin / 60.0);
        double rawHours = round(rawMin / 60.0);
        double ded = round(deducted / 60.0);

        boolean rest = holidays.isRest(date);
        double min = rest ? cfg.num("overtime.min.restday", 3) : cfg.num("overtime.min.workday", 2);
        if (hours < min) {
            String tail = ded > 0 ? "（已扣除休息 " + trim(ded) + " 小时）" : "";
            return new Span((rest ? "周末／节假日" : "工作日") + "加班满 " + trim(min) + " 小时才计入，当前可计入 "
                    + trim(hours) + " 小时" + tail + "，校验不通过", hours, rawHours, ded, e > 1440);
        }
        return new Span("", hours, rawHours, ded, e > 1440);
    }

    public String crossNote(Span sp, String end, String date) {
        if (!sp.cross() || !sp.ok()) return "";
        return "已识别为跨午夜加班：结束时间按次日 " + end + " 计算，整段归属 " + date + "（开始日），按当日系数折算。";
    }

    /** 自动模式下的扣除说明，给前端气泡用。 */
    public String deductNote(Span sp, String mode) {
        if (!sp.ok()) return "";
        if (STANDARD.equalsIgnoreCase(mode) || sp.deducted() <= 0) return "";
        return "已按自动模式扣除休息时段 " + trim(sp.deducted()) + " 小时，计入 " + trim(sp.hours()) + " 小时";
    }

    // ---------------- 调休 ----------------
    public String leaveSpanError(String start, String end) {
        return leaveSpanError(start, end, AUTO);
    }

    /** 返回空串表示通过；时长计算见 leaveSpan()。 */
    public String leaveSpanError(String start, String end, String mode) {
        int[] se = toSpan(start, end);
        if (se == null) return "请填写完整的调休时段";
        int s = se[0], e = se[1];
        if (s >= e) return "开始时间不能大于或等于结束时间";
        for (int[] b : lvBlock()) {
            for (int off = 0; off <= 1440; off += 1440) {
                if (overlaps(s, e, b[0] + off, b[1] + off))
                    return "调休时段不能落在 " + label(b[0], b[1]) + " 区间（该时段不可申请调休）";
            }
        }
        boolean standard = STANDARD.equalsIgnoreCase(mode);
        int deducted = standard ? 0 : overlapMinutes(s, e, lvRest());
        if ((e - s) - deducted <= 0) return "扣除午休后无可使用时长，请调整时段";
        return "";
    }

    /** 调休生效时长（AUTO 扣除午休）。 */
    public Span leaveSpan(String start, String end, String mode) {
        String err = leaveSpanError(start, end, mode);
        int[] se = toSpan(start, end);
        if (!err.isEmpty() || se == null) return new Span(err.isEmpty() ? "时段不合法" : err, 0, 0, 0, false);
        int s = se[0], e = se[1];
        boolean standard = STANDARD.equalsIgnoreCase(mode);
        int deducted = standard ? 0 : overlapMinutes(s, e, lvRest());
        return new Span("", round((e - s - deducted) / 60.0), round((e - s) / 60.0), round(deducted / 60.0), e > 1440);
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

    public List<int[]> overtimeBan() { return cfg.ranges("overtime.ban.json"); }

    public List<int[]> leaveBan() { return cfg.ranges("leave.ban.json"); }

    public static double round(double v) { return Math.round(v * 100) / 100.0; }

    private static String trim(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9) return String.valueOf((long) v);
        return String.valueOf(Math.round(v * 100) / 100.0);
    }
}
