package com.tiaoxiu.v4.service;

import com.tiaoxiu.v4.common.Db;
import com.tiaoxiu.v4.common.PageData;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 余额口径（与 v4.33 原型一致）：
 *   累计折算 earned = SUM(正常加班折算时长)
 *   已使用  used   = SUM(正常调休时长)
 *   可用余额 balance = earned - used
 * 离职员工余额冻结，不参与部门/岗位/排名等聚合。
 */
@Service
public class BalanceService {
    private final Db db;

    public BalanceService(Db db) { this.db = db; }

    public Map<String, Object> totals(long userId) {
        Map<String, Object> r = db.one("""
            SELECT
              (SELECT IFNULL(SUM(converted_hours), 0) FROM overtime_records
                WHERE user_id = :uid AND status = 'NORMAL') AS earned,
              (SELECT IFNULL(SUM(hours), 0) FROM leave_records
                WHERE user_id = :uid AND status = 'NORMAL') AS used
            """, new MapSqlParameterSource("uid", userId));
        double earned = r == null ? 0 : Db.num(r, "earned");
        double used = r == null ? 0 : Db.num(r, "used");
        return Map.of("earned", round(earned), "used", round(used), "balance", round(earned - used));
    }

    /** 追加一条流水。balance_after 取写入后的真实口径余额（records 为准，流水只负责可读留痕）。 */
    public void append(long userId, String bizType, double amount, String refType, String refNo, Long refId, String remark) {
        double after = round(((Number) totals(userId).get("balance")).doubleValue());
        db.insert("""
            INSERT INTO balance_logs (user_id, biz_type, amount, balance_after, ref_type, ref_no, ref_id, remark, operator_id)
            VALUES (:uid, :bt, :amt, :after, :rt, :rno, :rid, :rm, :op)
            """, new MapSqlParameterSource("uid", userId).addValue("bt", bizType)
                .addValue("amt", round(amount)).addValue("after", after)
                .addValue("rt", refType).addValue("rno", refNo).addValue("rid", refId)
                .addValue("rm", remark)
                .addValue("op", com.tiaoxiu.v4.common.Ctx.getOrNull() == null ? null : com.tiaoxiu.v4.common.Ctx.get().id()));
    }

    public PageData<Map<String, Object>> logs(long userId, int page, int size) {
        return db.page("SELECT COUNT(*) FROM balance_logs WHERE user_id = :uid",
                """
                SELECT id, biz_type, amount, balance_after, ref_type, ref_no, remark, created_at
                FROM balance_logs WHERE user_id = :uid ORDER BY created_at DESC, id DESC
                """,
                new MapSqlParameterSource("uid", userId), page, size);
    }

    /** 全体员工余额：支持姓名模糊、部门、岗位、日期区间与多字段排序。 */
    public List<Map<String, Object>> allStaff(String dept, String position, String kw,
                                              String from, String to, String sort) {
        // 离职/禁用账号不参与余额统计
        StringBuilder where = new StringBuilder(" WHERE u.status = 'ACTIVE' ");
        if (dept != null && !dept.isBlank()) where.append(" AND u.department = :dept ");
        if (position != null && !position.isBlank()) where.append(" AND u.position = :position ");
        if (kw != null && !kw.isBlank()) where.append(" AND u.name LIKE :kw ");

        String otFilter = "";
        String lvFilter = "";
        if (from != null && !from.isBlank()) { otFilter += " AND overtime_date >= :from "; lvFilter += " AND use_date >= :from "; }
        if (to != null && !to.isBlank()) { otFilter += " AND overtime_date <= :to "; lvFilter += " AND use_date <= :to "; }

        String order = buildOrder(sort);
        String sql = """
            SELECT u.id, u.username, u.name, u.department, u.position, u.status, u.balance_frozen,
                   IFNULL(o.earned, 0) AS earned, IFNULL(o.raw, 0) AS rawHours, IFNULL(l.used, 0) AS used,
                   IFNULL(o.earned, 0) - IFNULL(l.used, 0) AS balance
            FROM users u
            LEFT JOIN (SELECT user_id, SUM(converted_hours) earned, SUM(raw_hours) raw FROM overtime_records
                        WHERE status = 'NORMAL' %s GROUP BY user_id) o ON o.user_id = u.id
            LEFT JOIN (SELECT user_id, SUM(hours) used FROM leave_records
                        WHERE status = 'NORMAL' %s GROUP BY user_id) l ON l.user_id = u.id
            JOIN user_roles ur ON ur.user_id = u.id
            JOIN roles r ON r.id = ur.role_id AND r.code = 'EMPLOYEE'
            """.formatted(otFilter, lvFilter) + where + order;
        return db.list(sql, new MapSqlParameterSource()
                .addValue("dept", dept).addValue("position", position)
                .addValue("kw", kw == null ? null : "%" + kw.trim() + "%")
                .addValue("from", from).addValue("to", to));
    }

    /** 排序白名单：支持 name/earned/used/balance/rawHours，多字段用逗号分隔，如 "earned:desc,name:asc"。 */
    private String buildOrder(String sort) {
        Set<String> allow = Set.of("name", "earned", "used", "balance", "rawHours");
        List<String> parts = new ArrayList<>();
        if (sort != null && !sort.isBlank()) {
            for (String seg : sort.split(",")) {
                String[] kv = seg.split(":");
                String col = kv[0].trim();
                if (!allow.contains(col)) continue;
                String dir = kv.length > 1 && "desc".equalsIgnoreCase(kv[1].trim()) ? "DESC" : "ASC";
                String expr = switch (col) {
                    case "name" -> "u.name";
                    case "rawHours" -> "rawHours";
                    default -> col;
                };
                parts.add(expr + " " + dir);
            }
        }
        if (parts.isEmpty()) parts.add("balance DESC");
        parts.add("u.id ASC");   // 稳定排序，避免同值时顺序跳动
        return " ORDER BY " + String.join(", ", parts);
    }

    public static double round(double v) { return Math.round(v * 100) / 100.0; }
}
