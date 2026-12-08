package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.HolidayService;
import com.tiaoxiu.v4.service.LogService;
import com.tiaoxiu.v4.service.CalendarRecalcService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/holidays")
public class HolidayAdminController {
    private final HolidayService holidays;
    private final LogService logs;
    private final CalendarRecalcService recalc;

    public HolidayAdminController(HolidayService holidays, LogService logs, CalendarRecalcService recalc) {
        this.holidays = holidays;
        this.logs = logs;
        this.recalc = recalc;
    }

    @GetMapping
    public R list(@RequestParam(defaultValue = "0") int year) {
        int y = year == 0 ? LocalDate.now().getYear() : year;
        return R.ok(holidays.range(LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31)));
    }

    /** 日历变更属高风险：前端需二次确认弹窗，后端记录审计。 */
    @PostMapping
    public R save(@RequestBody Map<String, String> b) {
        Ctx.requireManager();
        LocalDate d = LocalDate.parse(b.get("date"));
        String old = holidays.dayType(d);
        holidays.upsert(d, b.get("type"), b.get("name"));
        holidays.invalidate();
        Map<String, Object> effect = recalc.recalc(d);
        logs.audit("节假日日历", "UPDATE", d.toString(),
                Map.of("dayType", old),
                Map.of("dayType", b.get("type"), "name", String.valueOf(b.get("name")),
                        "重算记录", effect.get("changed"), "余额变化", effect.get("balanceDelta")));
        return R.ok(effect);
    }

    /** 变更前预检：返回受影响记录数、人数、余额变化，供前端二次确认弹窗展示。 */
    @GetMapping("/preview")
    public R preview(@RequestParam String date, @RequestParam String type) {
        Ctx.requireManager();
        return R.ok(recalc.preview(LocalDate.parse(date), type));
    }

    /** 全量重算（导入日历后对齐历史数据）。 */
    @PostMapping("/recalc")
    public R recalcAll(@RequestParam(defaultValue = "0") int year) {
        Ctx.requireManager();
        int y = year == 0 ? LocalDate.now().getYear() : year;
        holidays.invalidate();
        Map<String, Object> r = recalc.recalcRange(LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31));
        logs.audit("节假日日历", "UPDATE", y + " 年全量重算", null, r);
        return R.ok(r);
    }

    @DeleteMapping("/{date}")
    public R delete(@PathVariable String date) {
        Ctx.requireManager();
        LocalDate d = LocalDate.parse(date);
        holidays.delete(d);
        holidays.invalidate();
        Map<String, Object> effect = recalc.recalc(d);
        logs.audit("节假日日历", "DELETE", date, null, Map.of("重算记录", effect.get("changed")));
        return R.ok();
    }
}
