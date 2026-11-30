package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.AuthService;
import com.tiaoxiu.v4.service.UserAdminService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserAdminService users;
    private final AuthService auth;

    public UserController(UserAdminService users, AuthService auth) {
        this.users = users;
        this.auth = auth;
    }

    @GetMapping
    public R list(@RequestParam Map<String, Object> f,
                  @RequestParam(defaultValue = "1") int page,
                  @RequestParam(defaultValue = "20") int size) {
        Ctx.requireManager();
        return R.ok(users.list(f, page, size));
    }

    @GetMapping("/{id}")
    public R detail(@PathVariable long id) {
        Ctx.requireManager();
        return R.ok(users.detail(id));
    }

    @PostMapping
    public R create(@RequestBody Map<String, Object> b) {
        return R.ok(users.create(b));
    }

    @PutMapping("/{id}")
    public R update(@PathVariable long id, @RequestBody Map<String, Object> b) {
        return R.ok(users.update(id, b));
    }

    @PostMapping("/{id}/status")
    public R status(@PathVariable long id, @RequestBody Map<String, String> b) {
        users.setStatus(id, b.get("status"), b.get("reason"));
        return R.ok();
    }

    @PostMapping("/{id}/resign")
    public R resign(@PathVariable long id, @RequestBody(required = false) Map<String, String> b) {
        users.resign(id, b == null ? null : b.get("date"));
        return R.ok();
    }

    @PostMapping("/{id}/reset-password")
    public R reset(@PathVariable long id, @RequestBody Map<String, String> b) {
        Ctx.requireAdmin();
        auth.resetPassword(id, b.get("password"));
        return R.ok();
    }

    @GetMapping("/options")
    public R options() { return R.ok(users.options()); }

    @PostMapping("/dict/{kind}")
    public R addDict(@PathVariable String kind, @RequestBody Map<String, String> b) {
        users.addDict(kind, b.get("name"));
        return R.ok();
    }
}
