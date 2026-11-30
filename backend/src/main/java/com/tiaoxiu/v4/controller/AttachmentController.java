package com.tiaoxiu.v4.controller;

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

    /** 预览/下载：每次请求都回源，禁缓存，关闭后即失效（防泄密）。 */
    @GetMapping("/{id}")
    public ResponseEntity<FileSystemResource> download(@PathVariable long id,
                                                       @RequestParam(defaultValue = "0") int download) {
        var meta = service.meta(id);
        Path p = service.pathOf(id);
        String name = String.valueOf(meta.get("fileName"));
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        String mime = String.valueOf(meta.get("mime"));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        (download == 1 ? "attachment" : "inline") + "; filename*=UTF-8''" + encoded)
                .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache, must-revalidate")
                .contentType(MediaType.parseMediaType(mime == null ? "application/octet-stream" : mime))
                .body(new FileSystemResource(p));
    }
}
