-- =============================================================
-- 调休管家 4.0 · v1.01 热修 01：补 leave_records.raw_hours
-- 背景：v1.01 让调休也支持双模式后，LeaveService 的查询/写入引用了
--       raw_hours（区间总时长），但 04_v1.01_calc_mode.sql 只给加班表加了该列，
--       导致调休台账查询报 "Unknown column 'l.raw_hours'"，页面 500、数据不显示。
-- 处理：补列并把历史数据的 raw_hours 回填为 hours（历史记录没有扣除，二者相等）。
-- 幂等：列已存在时跳过。
-- =============================================================
USE tiaoxiu_v4;

SET @exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = 'tiaoxiu_v4' AND TABLE_NAME = 'leave_records'
                  AND COLUMN_NAME = 'raw_hours');

SET @sql := IF(@exists = 0,
  'ALTER TABLE leave_records ADD COLUMN raw_hours DECIMAL(8,2) NOT NULL DEFAULT 0 COMMENT ''区间总时长'' AFTER hours',
  'SELECT ''raw_hours already exists'' AS msg');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 历史数据回填：未扣除，总时长 = 使用时长
UPDATE leave_records SET raw_hours = hours WHERE raw_hours = 0 AND hours > 0;

SELECT COUNT(*) AS leave_rows, SUM(raw_hours) AS raw_sum, SUM(hours) AS hours_sum FROM leave_records;
