-- =============================================================
-- v1.03 流水重建（按记录口径重放，修复历史 amount 与 balance_after 不一致）
-- 适用：测试账号或需要彻底对齐的账号；会丢弃 ADJUST 轨迹（编辑/作废明细）
-- 使用前务必备份：CREATE TABLE balance_logs_bak_<日期> AS SELECT ...
-- =============================================================

USE tiaoxiu_v4;

-- 参数：@uid
SET @uid := 29;

-- 0. 备份（一次性）
-- DROP TABLE IF EXISTS balance_logs_bak_20261204;
-- CREATE TABLE balance_logs_bak_20261204 AS SELECT * FROM balance_logs WHERE user_id = @uid;

START TRANSACTION;

-- 1. 清空该用户流水
DELETE FROM balance_logs WHERE user_id = @uid;

-- 2. 按加班记录重放（仅 NORMAL）
INSERT INTO balance_logs (user_id, biz_type, amount, balance_after, ref_type, ref_no, ref_id, remark, operator_id, created_at)
SELECT @uid, 'EARN', o.converted_hours, 0, 'OT', o.biz_no, o.id,
       CONCAT('加班折算 ', o.converted_hours, 'h'), o.created_by, o.created_at
FROM overtime_records o
WHERE o.user_id = @uid AND o.status = 'NORMAL'
ORDER BY o.created_at, o.id;

-- 3. 按调休记录重放（负数）
INSERT INTO balance_logs (user_id, biz_type, amount, balance_after, ref_type, ref_no, ref_id, remark, operator_id, created_at)
SELECT @uid, 'USE', -l.hours, 0, 'LV', l.biz_no, l.id,
       CONCAT('调休使用 ', l.hours, 'h'), l.created_by, l.created_at
FROM leave_records l
WHERE l.user_id = @uid AND l.status = 'NORMAL'
ORDER BY l.created_at, l.id;

COMMIT;

-- 4. 重算 balance_after（按时间顺序累计）
CREATE TEMPORARY TABLE tmp_bal AS
SELECT id, ROUND(SUM(amount) OVER (ORDER BY created_at, id), 2) AS new_after
FROM balance_logs WHERE user_id = @uid;
UPDATE balance_logs l JOIN tmp_bal t ON t.id = l.id SET l.balance_after = t.new_after;
DROP TEMPORARY TABLE tmp_bal;

-- 5. 校验：流水累计应等于记录口径余额
SELECT
  (SELECT ROUND(SUM(amount),2) FROM balance_logs WHERE user_id = @uid) AS 流水累计,
  ROUND(
    (SELECT COALESCE(SUM(converted_hours),0) FROM overtime_records WHERE user_id = @uid AND status='NORMAL')
    - (SELECT COALESCE(SUM(hours),0) FROM leave_records WHERE user_id = @uid AND status='NORMAL'), 2) AS 记录口径余额;
