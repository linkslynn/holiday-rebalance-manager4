package com.tiaoxiu.v4.service;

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

    public void update(String key, String value, Long by) {
        db.update("UPDATE system_config SET `value` = :v, updated_by = :by WHERE `key` = :k",
                new MapSqlParameterSource("v", value).addValue("by", by).addValue("k", key));
        cache.clear();
    }

    public Map<String, String> snapshot() {
        ensure();
        return new LinkedHashMap<>(cache);
    }
}
