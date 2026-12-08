package com.tiaoxiu.v4.controller;


import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.StatsService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/stats")
public class StatsController {
    private final StatsService stats;

    public StatsController(StatsService stats) { this.stats = stats; }

    @GetMapping("/overview")
    public R overview(@RequestParam(required = false) Integer year,
                      @RequestParam(required = false) String range,
                      @RequestParam(required = false) String posRange,
                      @RequestParam(required = false) String trendRange) {
        if (!Ctx.get().isManagerSide()) throw new BizException(403, "仅管理侧可查看全部门统计");
        return R.ok(stats.overview(year, range, posRange, trendRange));
    }

    @GetMapping("/me")
    public R me(@RequestParam(required = false) String range) {
        return R.ok(stats.myOverview(Ctx.get().id(), range));
    }

    @GetMapping("/trend")
    public R trend(@RequestParam(defaultValue = "12") int months) {
        if (!Ctx.get().isManagerSide()) throw new BizException(403, "无权限");
        return R.ok(stats.monthlyTrend(months));
    }

    @GetMapping("/high-water")
    public R highWater() {
        if (!Ctx.get().isManagerSide()) throw new BizException(403, "无权限");
        return R.ok(stats.highWater());
    }
}
