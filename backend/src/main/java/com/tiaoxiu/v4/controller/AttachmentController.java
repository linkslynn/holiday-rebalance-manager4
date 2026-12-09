package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.AttachmentService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

@RestController
@RequestMapping("/api/attachments")
public class AttachmentController {
    private final AttachmentService service;

    public AttachmentController(AttachmentService service) { this.service = service; }

    @PostMapping
    public R upload(@RequestParam("file") MultipartFile file,
                    @RequestParam(defaultValue = "APPEAL") String bizType) {
        return R.ok(service.upload(file, bizType));
    }

    /** 生成短时票据：前端拿 url 预览，不再把 JWT 拼进地址栏。 */
    @GetMapping("/{id}/ticket")
    public R ticket(@PathVariable long id) {
        service.assertVisible(id, Ctx.get());
        String ticket = service.ticket(id, Ctx.get().id());
        return R.ok(java.util.Map.of("ticket", ticket,
                "url", "/api/attachments/" + id + "?ticket=" + ticket,
                "expiresIn", 120));
    }

    @GetMapping("/{id}")
    public ResponseEntity<FileSystemResource> download(@PathVariable long id,
                                                       @RequestParam(defaultValue = "0") int download,
                                                       jakarta.servlet.http.HttpServletRequest request) {
        String ticket = request.getParameter("ticket");
        if (ticket != null && !ticket.isBlank()) {
            Ctx.User me = Ctx.getOrNull();
            if (me == null) throw new BizException(401, "请先登录");
            service.checkTicket(id, me.id(), ticket);
        } else if (!service.isPublicImage(id)) {
            service.assertVisible(id, Ctx.get());
        }
        var meta = service.meta(id);
        Path p = service.pathOf(id);
        String name = String.valueOf(meta.get("fileName"));
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        String mime = String.valueOf(meta.get("mime"));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        (download == 1 || !(("application/pdf".equals(mime))
                                || (mime.startsWith("image/") && !mime.toLowerCase().contains("svg")))
                                ? "attachment" : "inline") + "; filename*=UTF-8''" + encoded)
                .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache, must-revalidate")
                .contentType(MediaType.parseMediaType(mime == null ? "application/octet-stream" : mime))
                .body(new FileSystemResource(p));
    }
}
