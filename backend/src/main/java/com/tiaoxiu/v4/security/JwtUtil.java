package com.tiaoxiu.v4.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;

@Component
public class JwtUtil {
    private final SecretKey key;
    private final long expireMillis;

    public JwtUtil(@Value("${app.jwt.secret}") String secret,
                   @Value("${app.jwt.expire-hours:12}") long hours) {
        // HS256 要求密钥 ≥ 32 字节，配置里已保证长度
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expireMillis = hours * 3600_000L;
    }

    public String issue(long userId, String username, String name, List<String> roles, long tokenVersion) {
        Date now = new Date();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claims(Map.of(
                        "username", username,
                        "name", name,
                        "roles", roles,
                        "tv", tokenVersion))
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expireMillis))
                .signWith(key)
                .compact();
    }

    /** 令牌剩余有效期（毫秒） */
    public long remainingMillis(Claims c) {
        Date exp = c.getExpiration();
        return exp == null ? 0 : exp.getTime() - System.currentTimeMillis();
    }

    /** 是否需要在本次请求中续期（剩余不足 1/6 有效期，约 2 小时） */
    public boolean shouldRenew(Claims c) {
        return remainingMillis(c) < expireMillis / 6;
    }

    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }
}
