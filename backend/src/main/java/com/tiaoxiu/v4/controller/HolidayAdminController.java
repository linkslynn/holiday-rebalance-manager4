package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.HolidayService;
import com.tiaoxiu.v4.service.LogService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/holidays")
public class HolidayAdminController {
    private final HolidayService holidays;
    private final LogService logs;

    public HolidayAdminController(HolidayService holidays, LogService logs) {
        this.holidays = holidays;
        this.logs = logs;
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
        logs.audit("节假日日历", "UPDATE", d.toString(),
                Map.of("dayType", old), Map.of("dayType", b.get("type"), "name", String.valueOf(b.get("name"))));
        return R.ok();
    }

    @DeleteMapping("/{date}")
    public R delete(@PathVariable String date) {
        Ctx.requireManager();
        holidays.delete(LocalDate.parse(date));
        logs.audit("节假日日历", "DELETE", date, null, null);
        return R.ok();
    }
}
