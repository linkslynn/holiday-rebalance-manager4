package com.tiaoxiu.v4.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 启动时校验数据库结构与代码期望是否一致。
 *
 * 背景：v1.01 曾因 leave_records 缺少 raw_hours 一列，导致调休台账接口 500、页面空白，
 * 而应用照常启动、日志里只有一串 SQL 异常。为了让这类"代码跑在旧结构上"的问题在启动时就暴露，
 * 这里列出各表的关键列，缺失时直接拒绝启动并给出可执行的修复提示。
 *
 * 维护方式：新增/改名数据库列时，同步更新 REQUIRED；只做加列不做删列，因此忽略多余列。
 */
@Component
public class SchemaGuard implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(SchemaGuard.class);

    private static final Map<String, List<String>> REQUIRED = new LinkedHashMap<>();

    static {
        REQUIRED.put("users", List.of("id", "username", "name", "status", "must_change_pwd", "token_version"));
        REQUIRED.put("overtime_records", List.of("id", "user_id", "overtime_date", "start_time", "end_time",
                "raw_hours", "ratio", "converted_hours", "calc_mode", "deducted_hours", "status", "dedupe_key"));
        REQUIRED.put("leave_records", List.of("id", "user_id", "use_date", "start_time", "end_time",
                "hours", "raw_hours", "calc_mode", "deducted_hours", "status"));
        REQUIRED.put("appeals", List.of("id", "biz_no", "user_id", "kind", "status", "payload"));
        REQUIRED.put("disputes", List.of("id", "biz_no", "user_id", "target_type", "target_id", "status"));
        REQUIRED.put("resources", List.of("id", "code", "type"));
        REQUIRED.put("role_resources", List.of("role_id", "resource_id", "can_view", "can_create", "can_update"));
    }

    private final JdbcTemplate jdbc;

    public SchemaGuard(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : REQUIRED.entrySet()) {
            String table = e.getKey();
            List<String> actual;
            try {
                actual = jdbc.queryForList(
                        "SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
                        String.class, table);
            } catch (Exception ex) {
                problems.add("读取表结构失败：" + table + " -> " + ex.getMessage());
                continue;
            }
            if (actual.isEmpty()) {
                problems.add("缺少表：" + table);
                continue;
            }
            for (String col : e.getValue()) {
                if (!actual.contains(col)) problems.add("表 " + table + " 缺少列：" + col);
            }
        }

        if (problems.isEmpty()) {
            log.info("[SchemaGuard] 数据库结构校验通过（{} 张表）", REQUIRED.size());
            return;
        }

        StringBuilder sb = new StringBuilder("\n========== 数据库结构与代码不一致，已阻止启动 ==========\n");
        problems.forEach(p -> sb.append("  - ").append(p).append('\n'));
        sb.append("处理：按顺序执行 sql/ 下未应用的脚本（如 04_v1.01_calc_mode.sql、06_fix_leave_raw_hours.sql），")
          .append("确认列已补齐后再启动。\n")
          .append("说明：直接启动会让相关页面 500、前端空白，比启动失败更难排查。\n")
          .append("========================================================\n");
        log.error(sb.toString());
        throw new IllegalStateException("数据库结构校验未通过，详见启动日志 SchemaGuard 段");
    }
}
