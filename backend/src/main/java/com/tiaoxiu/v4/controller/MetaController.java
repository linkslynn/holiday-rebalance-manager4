package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.*;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** 前端启动所需的元数据：字典、规则阈值、节假日、待办计数。 */
@RestController
@RequestMapping("/api/meta")
public class MetaController {
    private final UserAdminService users;
    private final ConfigService cfg;
    private final RuleService rule;
    private final HolidayService holidays;
    private final StatsService stats;

    public MetaController(UserAdminService users, ConfigService cfg, RuleService rule,
                          HolidayService holidays, StatsService stats) {
        this.users = users;
        this.cfg = cfg;
        this.rule = rule;
        this.holidays = holidays;
        this.stats = stats;
    }

    @GetMapping
    public R meta() {
        Map<String, Object> m = new LinkedHashMap<>();
        Map<String, Object> opts = users.options();
        m.put("departments", opts.get("departments"));
        m.put("positions", opts.get("positions"));
        // 员工只返回本人，避免通讯录外泄（P1-04 同源问题）
        if (Ctx.get().isManagerSide()) {
            m.put("staff", opts.get("staff"));
        } else {
            m.put("staff", java.util.List.of(Map.of("id", Ctx.get().id(), "name", Ctx.get().name(),
                    "username", Ctx.get().username(),
                    "department", Ctx.get().department() == null ? "" : Ctx.get().department(),
                    "position", Ctx.get().position() == null ? "" : Ctx.get().position())));
        }
        m.put("rules", Map.of(
                "workdayRatio", cfg.num("leave.ratio.workday", 0.5),
                "restRatio", cfg.num("leave.ratio.rest", 1),
                "minWorkday", cfg.num("overtime.min.workday", 2),
                "minRest", cfg.num("overtime.min.restday", 3),
                "otBan", rule.overtimeBan(),
                "lvBan", rule.leaveBan(),
                "maxOtBatch", OvertimeService.MAX_BATCH,
                "maxLvBatch", LeaveService.MAX_BATCH,
                "attachmentMaxMb", cfg.num("attachment.max.mb", 15)));
        m.put("today", LocalDate.now().toString());
        m.put("configs", cfg.all());
        Ctx.User me = Ctx.get();
        m.put("pending", me.isManagerSide() ? stats.pendingCounts() : stats.myPending());
        return R.ok(m);
    }

    /** 某日期的日类型与系数（表单里选完日期即时算）。 */
    @GetMapping("/day-type")
    public R dayType(@RequestParam String date) {
        String t = holidays.dayType(date);
        return R.ok(Map.of(
                "date", date,
                "dayType", t,
                "holidayName", holidays.holidayName(LocalDate.parse(date)) == null ? "" : holidays.holidayName(LocalDate.parse(date)),
                "rest", holidays.isRest(date),
                "ratio", holidays.ratio(date, cfg.num("leave.ratio.workday", 0.5), cfg.num("leave.ratio.rest", 1))));
    }

    /** 加班时段试算：前端选择时间即调用，保证"改一个数就能看到折算结果"。 */
    @GetMapping("/calc-overtime")
    public R calcOvertime(@RequestParam String date, @RequestParam String start, @RequestParam String end,
                          @RequestParam(required = false, defaultValue = "AUTO") String mode) {
        RuleService.Span sp = rule.overtimeSpan(start, end, date, mode);
        double ratio = holidays.ratio(date, cfg.num("leave.ratio.workday", 0.5), cfg.num("leave.ratio.rest", 1));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("error", sp.err());
        m.put("hours", Math.round(sp.hours() * 100) / 100.0);
        m.put("rawHours", Math.round(sp.rawHours() * 100) / 100.0);
        m.put("deducted", Math.round(sp.deducted() * 100) / 100.0);
        m.put("calcMode", mode);
        m.put("cross", sp.cross());
        m.put("note", (rule.deductNote(sp, mode) + " " + rule.crossNote(sp, end, date)).trim());
        m.put("dayType", holidays.dayType(date));
        m.put("ratio", ratio);
        m.put("converted", Math.round(sp.hours() * ratio * 100) / 100.0);
        m.put("hint", rule.workdayHint(date, start));
        return R.ok(m);
    }

    @GetMapping("/calc-leave")
    public R calcLeave(@RequestParam String start, @RequestParam String end,
                       @RequestParam(required = false) String date,
                       @RequestParam(required = false, defaultValue = "AUTO") String mode) {
        RuleService.Span sp = rule.leaveSpan(start, end, mode);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("error", sp.err());
        m.put("hours", Math.round(sp.hours() * 100) / 100.0);
        m.put("rawHours", Math.round(sp.rawHours() * 100) / 100.0);
        m.put("deducted", Math.round(sp.deducted() * 100) / 100.0);
        m.put("calcMode", mode);
        if (date != null && !date.isBlank()) {
            m.put("rest", holidays.isRest(date));
            m.put("dayType", holidays.dayType(date));
        }
        return R.ok(m);
    }

    @GetMapping("/holidays")
    public R holidays(@RequestParam int year) {
        return R.ok(holidays.range(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)));
    }

    @GetMapping("/server-time")
    public R time() { return R.ok(Map.of("now", java.time.LocalDateTime.now().toString())); }
}
