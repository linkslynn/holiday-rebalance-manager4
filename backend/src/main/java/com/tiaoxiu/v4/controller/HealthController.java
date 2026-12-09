package com.tiaoxiu.v4.controller;

import com.tiaoxiu.v4.common.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/** 健康检查：不查库，供部署脚本与监控探活。 */
@RestController
public class HealthController {

    @GetMapping("/api/health")
    public R health() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "UP");
        m.put("name", "tiaoxiu-v4-backend");
        m.put("time", LocalDateTime.now().toString());
        return R.ok(m);
    }
}
