package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.OvertimeService;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/overtime")
public class OvertimeController {
    private final OvertimeService service;

    public OvertimeController(OvertimeService service) { this.service = service; }

    private Long scope(Long requested) {
        return Ctx.get().isManagerSide() ? requested : Ctx.get().id();
    }

    @GetMapping
    public R list(@RequestParam Map<String, Object> f,
                  @RequestParam(defaultValue = "1") int page,
                  @RequestParam(defaultValue = "20") int size) {
        return R.ok(service.query(f, page, size, scope(null)));
    }

    @GetMapping("/{id}")
    public R get(@PathVariable long id) {
        Map<String, Object> r = service.get(id);
        if (!Ctx.get().isManagerSide() && !Ctx.get().id().equals(((Number) r.get("userId")).longValue()))
            return R.fail(403, "只能查看自己的记录");
        return R.ok(r);
    }

    @PostMapping
    public R create(@RequestBody Map<String, Object> b) {
        Ctx.requireManager();
        return R.ok(service.create(toReq(b), "ADMIN"));
    }

    @PostMapping("/batch")
    public R batch(@RequestBody Map<String, Object> b) {
        Ctx.requireManager();
        List<?> raw = (List<?>) b.getOrDefault("items", List.of());
        List<OvertimeService.OtReq> reqs = new ArrayList<>();
        for (Object o : raw) {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            reqs.add(toReq(m));
        }
        return R.ok(service.createBatch(reqs, "ADMIN"));
    }

    @PutMapping("/{id}")
    public R update(@PathVariable long id, @RequestBody Map<String, Object> b) {
        Ctx.requireManager();
        return R.ok(service.update(id, toReq(b)));
    }

    @PostMapping("/{id}/void")
    public R voidRecord(@PathVariable long id, @RequestBody Map<String, String> b) {
        Ctx.requireManager();
        service.voidRecord(id, b.get("reason"));
        return R.ok();
    }

    @PostMapping("/{id}/restore")
    public R restore(@PathVariable long id, @RequestBody Map<String, String> b) {
        Ctx.requireManager();
        service.restore(id, b.get("reason"));
        return R.ok();
    }

    static OvertimeService.OtReq toReq(Map<String, Object> b) {
        return new OvertimeService.OtReq(
                lng(b.get("userId")), str(b.get("date")), str(b.get("mode")),
                str(b.get("start")), str(b.get("end")), str(b.get("clock")),
                dbl(b.get("convertedHours")), str(b.get("remark")), null);
    }

    static Long lng(Object o) {
        if (o == null || String.valueOf(o).isBlank()) return null;
        if (o instanceof Number n) return n.longValue();
        try { return Long.parseLong(String.valueOf(o)); } catch (Exception e) { return null; }
    }

    static Double dbl(Object o) {
        if (o == null || String.valueOf(o).isBlank()) return null;
        if (o instanceof Number n) return n.doubleValue();
        try { return Double.parseDouble(String.valueOf(o)); } catch (Exception e) { return null; }
    }

    static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
