package com.tiaoxiu.v4.common;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 轻量数据访问层：显式 SQL + 列名转驼峰。
 * 20 张表规模下比 JPA 更可控，改表即改 SQL，不依赖实体映射。
 */
@Component
public class Db {
    private final NamedParameterJdbcTemplate jdbc;

    public Db(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    public static MapSqlParameterSource p(Object... kv) {
        MapSqlParameterSource m = new MapSqlParameterSource();
        for (int i = 0; i + 1 < kv.length; i += 2) m.addValue(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }

    public List<Map<String, Object>> list(String sql, MapSqlParameterSource p) {
        List<Map<String, Object>> raw = jdbc.queryForList(sql, p == null ? new MapSqlParameterSource() : p);
        List<Map<String, Object>> out = new ArrayList<>(raw.size());
        for (Map<String, Object> r : raw) out.add(camel(r));
        return out;
    }

    public List<Map<String, Object>> list(String sql) { return list(sql, null); }

    public Map<String, Object> one(String sql, MapSqlParameterSource p) {
        List<Map<String, Object>> l = list(sql, p);
        return l.isEmpty() ? null : l.get(0);
    }

    public long count(String sql, MapSqlParameterSource p) {
        Long v = jdbc.queryForObject(sql, p == null ? new MapSqlParameterSource() : p, Long.class);
        return v == null ? 0 : v;
    }

    public int update(String sql, MapSqlParameterSource p) {
        return jdbc.update(sql, p == null ? new MapSqlParameterSource() : p);
    }

    public long insert(String sql, MapSqlParameterSource p) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(sql, p, kh);
        Number n = kh.getKey();
        return n == null ? 0 : n.longValue();
    }

    /** 统一分页：先 count 再取当前页。 */
    public PageData<Map<String, Object>> page(String countSql, String listSql,
                                             MapSqlParameterSource p, int page, int size) {
        return page(countSql, listSql, p, page, size, true);
    }

    /** 导出等明确需要全量的场景：不裁剪 size。 */
    public PageData<Map<String, Object>> pageUnbounded(String countSql, String listSql,
                                                       MapSqlParameterSource p, int page, int size) {
        return page(countSql, listSql, p, page, size, false);
    }

    private PageData<Map<String, Object>> page(String countSql, String listSql,
                                              MapSqlParameterSource p, int page, int size, boolean capSize) {
        long total = count(countSql, p);
        MapSqlParameterSource q = new MapSqlParameterSource();
        if (p != null) q.addValues(p.getValues());
        int sz = size <= 0 ? 20 : (capSize ? Math.min(size, 200) : size);
        int pages = (int) Math.ceil(total / (double) sz);
        int cur = Math.max(1, Math.min(page, Math.max(pages, 1)));
        q.addValue("_offset", (cur - 1) * sz);
        q.addValue("_size", sz);
        List<Map<String, Object>> rows = list(listSql + " LIMIT :_offset, :_size", q);
        return new PageData<>(total, cur, sz, rows);
    }

    // ---------- 类型规整 ----------
    public static String str(Map<String, Object> m, String k) {
        Object v = m.get(k);
        return v == null ? null : String.valueOf(v);
    }

    public static double num(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) return 0;
        if (v instanceof BigDecimal b) return b.doubleValue();
        if (v instanceof Number n) return n.doubleValue();
        if (v instanceof Boolean bo) return bo ? 1 : 0;
        return Double.parseDouble(String.valueOf(v));
    }

    public static Long lng(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) return null;
        if (v instanceof Number n) return n.longValue();
        if (v instanceof Boolean bo) return bo ? 1L : 0L;
        return Long.parseLong(String.valueOf(v));
    }

    public static Integer intg(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) return null;
        if (v instanceof Number n) return n.intValue();
        if (v instanceof Boolean bo) return bo ? 1 : 0;
        return Integer.parseInt(String.valueOf(v));
    }

    /** 统一把时间/日期/时长转成前端可直接展示的字符串。 */
    public static Object normalize(Object v) {
        if (v == null) return null;
        if (v instanceof Timestamp ts) return ts.toLocalDateTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        if (v instanceof LocalDateTime dt) return dt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        if (v instanceof java.sql.Date d) return d.toLocalDate().toString();
        if (v instanceof LocalDate d) return d.toString();
        if (v instanceof java.sql.Time t) return t.toLocalTime().toString();
        if (v instanceof LocalTime t) return t.toString();
        if (v instanceof BigDecimal b) return b.stripTrailingZeros();
        return v;
    }

    private static Map<String, Object> camel(Map<String, Object> row) {
        Map<String, Object> m = new LinkedHashMap<>(row.size());
        for (Map.Entry<String, Object> e : row.entrySet()) {
            m.put(toCamel(e.getKey()), normalize(e.getValue()));
        }
        return m;
    }

    public static String toCamel(String s) {
        if (s == null || s.indexOf('_') < 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        boolean up = false;
        for (char c : s.toCharArray()) {
            if (c == '_') { up = true; continue; }
            sb.append(up ? Character.toUpperCase(c) : c);
            up = false;
        }
        return sb.toString();
    }
}
