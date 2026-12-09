package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Db;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ConfigService {
    private final Db db;
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public ConfigService(Db db) { this.db = db; }

    private void ensure() {
        if (!cache.isEmpty()) return;
        for (Map<String, Object> r : db.list("SELECT `key`, `value` FROM system_config")) {
            cache.put(Db.str(r, "key"), Db.str(r, "value"));
        }
    }

    public String get(String key, String def) {
        ensure();
        String v = cache.get(key);
        return v == null ? def : v;
    }

    public double num(String key, double def) {
        try { return Double.parseDouble(get(key, String.valueOf(def))); } catch (Exception e) { return def; }
    }

    /** 读取 [[a,b],...] 形式的区间配置（分钟）。 */
    public List<int[]> ranges(String key) {
        String v = get(key, "[]");
        List<int[]> out = new java.util.ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[\\s*(\\d+)\\s*,\\s*(\\d+)\\s*]").matcher(v);
        while (m.find()) out.add(new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))});
        return out;
    }

    public List<Map<String, Object>> all() {
        return db.list("SELECT `key`, `value`, label, description, updated_at FROM system_config ORDER BY id");
    }

    public String update(String key, String value, Long by) {
        MapSqlParameterSource p = new MapSqlParameterSource("k", key);
        if (db.count("SELECT COUNT(*) FROM system_config WHERE `key` = :k", p) == 0)
            throw new BizException(404, "配置项不存在：" + key);
        String v = validate(key, value);
        db.update("UPDATE system_config SET `value` = :v, updated_by = :by WHERE `key` = :k",
                new MapSqlParameterSource("v", v).addValue("by", by).addValue("k", key));
        cache.clear();
        return v;
    }

    /** 配置值校验：避免把比例写成字母、把禁用时段写成坏 JSON。 */
    private String validate(String key, String value) {
        if (value == null || value.isBlank()) throw new BizException("配置值不能为空");
        String v = value.trim();
        switch (key) {
            case "system.name" -> {
                if (v.length() > 40) throw new BizException("系统名称不能超过 40 个字符");
            }
            case "leave.ratio.workday", "leave.ratio.rest" -> number(v, 0, 2, "折算比例应在 0–2 之间");
            case "overtime.min.workday", "overtime.min.restday" -> number(v, 0, 12, "最低起算时长应在 0–12 小时之间");
            case "attachment.max.mb" -> integer(v, 1, 100, "附件上限应为 1–100 的整数");
            case "pwd.min.length" -> integer(v, 6, 64, "口令最小长度应为 6–64 的整数");
            case "balance.battery.ms" -> integer(v, 200, 10000, "动画时长应为 200–10000 的整数");
            case "overtime.ban.json", "leave.ban.json" -> checkRanges(v);
            default -> {
                if (v.length() > 500) throw new BizException("配置值过长");
            }
        }
        return v;
    }

    private void number(String v, double min, double max, String msg) {
        double d;
        try { d = Double.parseDouble(v); } catch (Exception e) { throw new BizException(msg); }
        if (d < min || d > max) throw new BizException(msg);
    }

    private void integer(String v, int min, int max, String msg) {
        int n;
        try { n = Integer.parseInt(v); } catch (Exception e) { throw new BizException(msg); }
        if (n < min || n > max) throw new BizException(msg);
    }

    /** 校验 [[开始分钟,结束分钟], ...]：允许空数组，区间必须 0<=开始<结束<=1440。 */
    private void checkRanges(String v) {
        if (!v.matches("^\\[\\s*(\\[\\s*\\d+\\s*,\\s*\\d+\\s*]\\s*,?\\s*)*]\\s*$"))
            throw new BizException("时段配置格式不正确，应形如 [[750,840],[1080,1110]]");
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\\[\\s*(\\d+)\\s*,\\s*(\\d+)\\s*]").matcher(v);
        while (m.find()) {
            int a = Integer.parseInt(m.group(1));
            int b = Integer.parseInt(m.group(2));
            if (a < 0 || b > 1440 || a >= b)
                throw new BizException("每个时段需满足 0 ≤ 开始 < 结束 ≤ 1440");
        }
    }

    public Map<String, String> snapshot() {
        ensure();
        return new LinkedHashMap<>(cache);
    }
}
