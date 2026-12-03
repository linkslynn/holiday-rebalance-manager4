package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.AnnouncementService;
import com.tiaoxiu.v4.service.NotificationService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class MessageController {
    private final NotificationService notify;
    private final AnnouncementService ann;

    public MessageController(NotificationService notify, AnnouncementService ann) {
        this.notify = notify;
        this.ann = ann;
    }

    @GetMapping("/messages")
    public R list(@RequestParam(defaultValue = "1") int page,
                  @RequestParam(defaultValue = "20") int size,
                  @RequestParam(required = false) String unread) {
        return R.ok(notify.list(page, size, unread));
    }

    @GetMapping("/messages/timeline")
    public R timeline(@RequestParam(defaultValue = "200") int limit,
                     @RequestParam(required = false) String keyword) {
        return R.ok(Map.of(
                "rows", notify.timeline(limit, keyword),
                "unread", notify.unreadCount()));
    }

    @GetMapping("/messages/unread-count")
    public R unread() { return R.ok(notify.summary()); }

    @PostMapping("/messages/{id}/read")
    public R read(@PathVariable long id) { notify.markRead(id); return R.ok(); }

    @PostMapping("/messages/read-all")
    public R readAll() { notify.markAllRead(); return R.ok(); }

    // ---- 公告 ----
    @GetMapping("/announcements")
    public R listAnn(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return R.ok(ann.list(page, size));
    }

    @GetMapping("/announcements/{id}")
    public R annDetail(@PathVariable long id) { return R.ok(ann.detail(id)); }

    @PostMapping("/announcements")
    public R createAnn(@RequestBody Map<String, Object> b) {
        @SuppressWarnings("unchecked")
        java.util.List<String> scope = (java.util.List<String>) b.get("scope");
        return R.ok(ann.create(String.valueOf(b.get("title")), String.valueOf(b.get("bodyHtml")),
                String.valueOf(b.getOrDefault("scopeType", "ALL")), scope));
    }

    @PostMapping("/announcements/{id}/read")
    public R annRead(@PathVariable long id) { return R.ok(ann.markRead(id)); }

    @DeleteMapping("/announcements/{id}")
    public R annDelete(@PathVariable long id) { ann.delete(id); return R.ok(); }

    @GetMapping("/announcements/targets")
    public R targets() { return R.ok(ann.targets()); }
}
