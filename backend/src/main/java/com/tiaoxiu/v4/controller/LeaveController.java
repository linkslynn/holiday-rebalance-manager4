package com.tiaoxiu.v4.controller;


import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.LeaveService;
import com.tiaoxiu.v4.service.ExcelService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/leave")
public class LeaveController {
    private final LeaveService service;
    private final ExcelService excel;

    public LeaveController(LeaveService service, ExcelService excel) {
        this.service = service;
        this.excel = excel;
    }

    @GetMapping
    public R list(@RequestParam Map<String, Object> f,
                  @RequestParam(defaultValue = "1") int page,
                  @RequestParam(defaultValue = "20") int size) {
        Long scope = Ctx.get().isManagerSide() ? null : Ctx.get().id();
        return R.ok(service.query(f, page, size, scope));
    }

    @GetMapping("/template")
    public ResponseEntity<byte[]> template() {
        byte[] body = excel.leaveTemplate();
        String name = URLEncoder.encode("调休台账导入模板.xlsx", StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + name)
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }

    @PostMapping("/import")
    public R importFile(@RequestParam("file") MultipartFile file) {
        Ctx.requireManager();
        if (file == null || file.isEmpty()) return R.fail("请选择要导入的 xlsx 文件");
        return R.ok(excel.importLeave(file));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam Map<String, Object> f) {
        byte[] body = excel.exportLeave(f);
        String name = URLEncoder.encode("调休台账-" + java.time.LocalDate.now() + ".xlsx", StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + name)
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }

    @GetMapping("/{id}")
    public R get(@PathVariable long id) {
        Map<String, Object> r = service.get(id);
        if (!Ctx.get().isManagerSide() && !Ctx.get().id().equals(((Number) r.get("userId")).longValue()))
            throw new BizException(403, "只能查看自己的记录");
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
        List<LeaveService.LvReq> reqs = new ArrayList<>();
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

    static LeaveService.LvReq toReq(Map<String, Object> b) {
        return new LeaveService.LvReq(OvertimeController.lng(b.get("userId")), OvertimeController.str(b.get("date")),
                OvertimeController.str(b.get("start")), OvertimeController.str(b.get("end")),
                OvertimeController.str(b.get("remark")), null, OvertimeController.str(b.get("calcMode")));
    }
}
