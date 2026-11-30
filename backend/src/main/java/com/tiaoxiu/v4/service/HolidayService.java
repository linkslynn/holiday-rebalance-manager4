package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.BizException;
import com.tiaoxiu.v4.common.Db;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 日历与折算规则：
 * 日类型优先级 节假日表 > 周末推断；系数 工作日/补班 0.5，休息日/节假日 1。
 */
@Service
public class HolidayService {
    private final Db db;
    /** 日历一年 365 行、只读居多，做一层内存缓存，写操作时整体失效。 */
    private final Map<String, String> typeCache = new ConcurrentHashMap<>();
    private final Map<String, String> nameCache = new ConcurrentHashMap<>();

    public HolidayService(Db db) { this.db = db; }

    public void invalidate() { typeCache.clear(); nameCache.clear(); }

    private void ensureLoaded() {
        if (!typeCache.isEmpty()) return;
        List<Map<String, Object>> rows = db.list("SELECT `date`, `type`, name FROM holidays");
        for (Map<String, Object> r : rows) {
            String d = Db.str(r, "date");
            typeCache.put(d, Db.str(r, "type"));
            String n = Db.str(r, "name");
            if (n != null) nameCache.put(d, n);
        }
    }

    /** 日类型：WORKDAY / RESTDAY / HOLIDAY / MAKEUP / LEGAL。 */
    public String dayType(LocalDate date) {
        ensureLoaded();
        String key = date.toString();
        String t = typeCache.get(key);
        if (t != null) return t;
        DayOfWeek w = date.getDayOfWeek();
        return (w == DayOfWeek.SATURDAY || w == DayOfWeek.SUNDAY) ? "RESTDAY" : "WORKDAY";
    }

    public String dayType(String date) { return dayType(LocalDate.parse(date)); }

    public String holidayName(LocalDate date) {
        ensureLoaded();
        return nameCache.get(date.toString());
    }

    public boolean isRest(String date) {
        String t = dayType(date);
        return "RESTDAY".equals(t) || "HOLIDAY".equals(t) || "LEGAL".equals(t);
    }

    public double ratio(String date, double workdayRatio, double restRatio) {
        String t = dayType(date);
        return ("WORKDAY".equals(t) || "MAKEUP".equals(t)) ? workdayRatio : restRatio;
    }

    /** 日历列表（按年月或区间）。 */
    public List<Map<String, Object>> range(LocalDate from, LocalDate to) {
        return db.list("""
            SELECT id, `date`, `type`, name, official_type, auto, updated_at
            FROM holidays WHERE `date` BETWEEN :from AND :to ORDER BY `date`
            """, new MapSqlParameterSource("from", from).addValue("to", to));
    }

    public void upsert(LocalDate date, String type, String name) {
        if (!List.of("WORKDAY", "RESTDAY", "HOLIDAY", "MAKEUP").contains(type))
            throw new BizException("日类型不合法：" + type);
        db.update("""
            INSERT INTO holidays (`date`, `type`, name, official_type, auto, updated_by)
            VALUES (:d, :t, :n, :t, 0, :by)
            ON DUPLICATE KEY UPDATE `type` = :t, name = :n, auto = 0, updated_by = :by
            """, new MapSqlParameterSource("d", date).addValue("t", type)
                .addValue("n", name).addValue("by", com.tiaoxiu.v4.common.Ctx.get().id()));
        invalidate();
    }

    public void delete(LocalDate date) {
        db.update("DELETE FROM holidays WHERE `date` = :d", new MapSqlParameterSource("d", date));
        invalidate();
    }
}
