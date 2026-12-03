package com.tiaoxiu.v4.controller;


import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.OvertimeService;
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
@RequestMapping("/api/overtime")
public class OvertimeController {
    private final OvertimeService service;
    private final ExcelService excel;

    public OvertimeController(OvertimeService service, ExcelService excel) {
        this.service = service;
        this.excel = excel;
    }

    private Long scope(Long requested) {
        return Ctx.get().isManagerSide() ? requested : Ctx.get().id();
    }

    @GetMapping
    public R list(@RequestParam Map<String, Object> f,
                  @RequestParam(defaultValue = "1") int page,
                  @RequestParam(defaultValue = "20") int size) {
        return R.ok(service.query(f, page, size, scope(null)));
    }

    @GetMapping("/template")
    public ResponseEntity<byte[]> template() {
        byte[] body = excel.overtimeTemplate();
        String name = URLEncoder.encode("加班台账导入模板.xlsx", StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + name)
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }

    @PostMapping("/import")
    public R importFile(@RequestParam("file") MultipartFile file) {
        Ctx.requireManager();
        if (file == null || file.isEmpty()) return R.fail("请选择要导入的 xlsx 文件");
        return R.ok(excel.importOvertime(file));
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
        return R.ok(service.create(toReq(b), "ADMIN", ids(b.get("attachmentIds"))));
    }

    private static List<Long> ids(Object o) {
        List<Long> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object x : l) {
            try { out.add(Long.parseLong(String.valueOf(x))); } catch (Exception ignore) {}
        }
        return out;
    }

    /** 导出：按当前筛选条件导出 xlsx（姓名/日期区间/状态可单独或组合）。 */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam Map<String, Object> f) {
        byte[] body = excel.exportOvertime(f);
        String name = URLEncoder.encode("加班台账-" + java.time.LocalDate.now() + ".xlsx", StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + name)
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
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
        return R.ok(service.update(id, toReq(b), ids(b.get("attachmentIds"))));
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
                dbl(b.get("convertedHours")), str(b.get("remark")), null, str(b.get("calcMode")));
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
