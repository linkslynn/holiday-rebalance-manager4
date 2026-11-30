package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.AppealService;
import com.tiaoxiu.v4.service.DisputeService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 员工侧：补录申请 + 记录疑问 + 我的申请合并列表。 */
@RestController
@RequestMapping("/api")
public class MyApplicationController {
    private final AppealService appeals;
    private final DisputeService disputes;

    public MyApplicationController(AppealService appeals, DisputeService disputes) {
        this.appeals = appeals;
        this.disputes = disputes;
    }

    @PostMapping("/appeals")
    public R createAppeal(@RequestBody Map<String, Object> b) {
        List<Long> att = ids(b.get("attachmentIds"));
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) b.get("payload");
        return R.ok(appeals.create(String.valueOf(b.get("kind")), payload, att));
    }

    @GetMapping("/appeals")
    public R listAppeals(@RequestParam Map<String, Object> f,
                         @RequestParam(defaultValue = "1") int page,
                         @RequestParam(defaultValue = "20") int size) {
        Long scope = Ctx.get().isManagerSide() && "true".equals(String.valueOf(f.get("all"))) ? null : Ctx.get().id();
        return R.ok(appeals.query(f, page, size, scope));
    }

    @GetMapping("/appeals/{id}")
    public R appealDetail(@PathVariable long id) { return R.ok(appeals.detail(id)); }

    @PostMapping("/appeals/{id}/withdraw")
    public R withdrawAppeal(@PathVariable long id) { appeals.withdraw(id); return R.ok(); }

    @PostMapping("/disputes")
    public R createDispute(@RequestBody Map<String, Object> b) {
        @SuppressWarnings("unchecked")
        Map<String, Object> proposed = (Map<String, Object>) b.get("proposed");
        return R.ok(disputes.create(String.valueOf(b.get("targetType")),
                ((Number) b.get("targetId")).longValue(), String.valueOf(b.get("reasonType")),
                b.get("remark") == null ? null : String.valueOf(b.get("remark")),
                proposed, ids(b.get("attachmentIds"))));
    }

    @GetMapping("/disputes")
    public R listDisputes(@RequestParam Map<String, Object> f,
                          @RequestParam(defaultValue = "1") int page,
                          @RequestParam(defaultValue = "20") int size) {
        Long scope = Ctx.get().isManagerSide() && "true".equals(String.valueOf(f.get("all"))) ? null : Ctx.get().id();
        return R.ok(disputes.query(f, page, size, scope));
    }

    @GetMapping("/disputes/{id}")
    public R disputeDetail(@PathVariable long id) { return R.ok(disputes.detail(id)); }

    @PostMapping("/disputes/{id}/withdraw")
    public R withdrawDispute(@PathVariable long id) { disputes.withdraw(id); return R.ok(); }

    private static List<Long> ids(Object o) {
        if (!(o instanceof List<?> l)) return List.of();
        return l.stream().map(x -> x instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(x))).toList();
    }
}
