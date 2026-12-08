package com.tiaoxiu.v4.controller;


import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.BalanceService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/balance")
public class BalanceController {
    private final BalanceService service;

    public BalanceController(BalanceService service) { this.service = service; }

    @GetMapping("/me")
    public R mine() { return R.ok(service.totals(Ctx.get().id())); }

    @GetMapping("/logs")
    public R logs(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return R.ok(service.logs(Ctx.get().id(), page, size));
    }

    @GetMapping("/staff")
    public R staff(@RequestParam(required = false) String dept,
                   @RequestParam(required = false) String position,
                   @RequestParam(required = false) String kw,
                   @RequestParam(required = false) String from,
                   @RequestParam(required = false) String to,
                   @RequestParam(required = false) String sort) {
        if (!Ctx.get().isManagerSide()) throw new BizException(403, "无权限查看全员余额");
        List<Map<String, Object>> rows = service.allStaff(dept, position, kw, from, to, sort);
        double total = rows.stream().mapToDouble(r -> ((Number) r.get("balance")).doubleValue()).sum();
        return R.ok(Map.of("rows", rows, "totalBalance", Math.round(total * 100) / 100.0));
    }
}
