package com.tiaoxiu.v4.security;

import com.tiaoxiu.v4.common.BizException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 接口限流（P3-11）：按 IP 计数，读接口 300 次/分钟、写接口 30 次/分钟。
 * 单实例部署用内存桶即可；集群部署需换成 Redis 计数。
 */
@Component
public class RateLimitInterceptor implements HandlerInterceptor {
    private static final int READ_LIMIT = 1200;
    private static final int WRITE_LIMIT = 120;
    private static final long WINDOW_MS = 60_000L;

    private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicLong count = new java.util.concurrent.atomic.AtomicLong();

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        String ip = clientIp(req);
        boolean write = !("GET".equalsIgnoreCase(req.getMethod()) || "OPTIONS".equalsIgnoreCase(req.getMethod()));
        int limit = write ? WRITE_LIMIT : READ_LIMIT;
        String key = ip + "|" + (write ? "w" : "r");
        long now = System.currentTimeMillis();
        Deque<Long> q = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > WINDOW_MS) q.pollFirst();
            if (q.size() >= limit) {
                throw new BizException(429, "操作过于频繁（每 IP 每分钟 " + limit + " 次），请稍后再试");
            }
            q.addLast(now);
        }
        // 每 512 次请求清理一次空桶与过期桶，避免伪造来源导致内存增长
        if (count.incrementAndGet() % 512 == 0) {
            buckets.entrySet().removeIf(e -> {
                Deque<Long> dq = e.getValue();
                synchronized (dq) { return dq.isEmpty() || now - dq.peekLast() > WINDOW_MS; }
            });
        }
        return true;
    }

    /** 只按真实连接地址计数；不信任可伪造的 X-Forwarded-For。 */
    private static String clientIp(HttpServletRequest req) {
        return req.getRemoteAddr();
    }
}
