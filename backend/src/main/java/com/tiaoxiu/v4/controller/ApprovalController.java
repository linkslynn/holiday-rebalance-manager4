package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.AppealService;
import com.tiaoxiu.v4.service.DisputeService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 审批中心：一条一条处理，不提供批量（需求 41.11）。 */
@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {
    private final AppealService appeals;
    private final DisputeService disputes;

    public ApprovalController(AppealService appeals, DisputeService disputes) {
        this.appeals = appeals;
        this.disputes = disputes;
    }

    @PostMapping("/appeals/{id}/approve")
    public R approveAppeal(@PathVariable long id, @RequestBody(required = false) Map<String, String> b) {
        Ctx.requireManager();
        return R.ok(appeals.approve(id, b == null ? null : b.get("remark")));
    }

    @PostMapping("/appeals/{id}/reject")
    public R rejectAppeal(@PathVariable long id, @RequestBody Map<String, String> b) {
        Ctx.requireManager();
        return R.ok(appeals.reject(id, b.get("reason")));
    }

    @PostMapping("/disputes/{id}/accept")
    public R acceptDispute(@PathVariable long id, @RequestBody(required = false) Map<String, String> b) {
        Ctx.requireManager();
        return R.ok(disputes.accept(id, b == null ? null : b.get("reply")));
    }

    @PostMapping("/disputes/{id}/reject")
    public R rejectDispute(@PathVariable long id, @RequestBody Map<String, String> b) {
        Ctx.requireManager();
        return R.ok(disputes.reject(id, b.get("reason")));
    }
}
