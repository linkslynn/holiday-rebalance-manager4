package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.Ctx;
import com.tiaoxiu.v4.common.Db;
import com.tiaoxiu.v4.common.R;
import com.tiaoxiu.v4.service.AuthService;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final AuthService auth;
    private final Db db;

    public AuthController(AuthService auth, Db db) {
        this.auth = auth;
        this.db = db;
    }

    @PostMapping("/auth/login")
    public R login(@RequestBody Map<String, String> body) {
        return R.ok(auth.login(body.get("username"), body.get("password")));
    }

    @PostMapping("/auth/logout")
    public R logout() {
        auth.logout();
        return R.ok();
    }

    @GetMapping("/me")
    public R me() { return R.ok(auth.me()); }

    @PostMapping("/me/password")
    public R changePwd(@RequestBody Map<String, String> body) {
        auth.changePassword(body.get("oldPassword"), body.get("newPassword"), body.get("confirmPassword"));
        return R.ok();
    }

    /** 个人中心自助修改：仅邮箱与手机号。 */
    @PutMapping("/me/profile")
    public R updateProfile(@RequestBody Map<String, Object> body) {
        Ctx.User me = Ctx.get();
        String email = body.get("email") == null ? null : String.valueOf(body.get("email")).trim();
        if (email != null && !email.isBlank() && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
            return R.fail("邮箱格式不正确");
        db.update("UPDATE users SET email = :em, phone = :ph WHERE id = :id",
                new MapSqlParameterSource("em", email)
                        .addValue("ph", body.get("phone") == null ? null : String.valueOf(body.get("phone")))
                        .addValue("id", me.id()));
        return R.ok(auth.me());
    }
}
