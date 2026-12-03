-- =============================================================
-- 调休管家 4.0 · v1.01 增量（P1 第一批）
-- 1) 加班/调休增加"计算模式"：AUTO 自动扣除休息时段 / STANDARD 标准不扣除
-- 2) 记录扣除时长，便于台账展示与事后追溯
-- =============================================================
USE tiaoxiu_v4;

ALTER TABLE overtime_records
  ADD COLUMN calc_mode VARCHAR(10) NOT NULL DEFAULT 'AUTO' COMMENT 'AUTO 自动扣除休息时段 / STANDARD 标准（不扣除，备注必填）' AFTER mode,
  ADD COLUMN deducted_hours DECIMAL(8,2) NOT NULL DEFAULT 0 COMMENT '被扣除的休息时长（自动模式）' AFTER raw_hours;

ALTER TABLE leave_records
  ADD COLUMN calc_mode VARCHAR(10) NOT NULL DEFAULT 'AUTO' COMMENT 'AUTO 自动扣除午休 / STANDARD 标准（不扣除，备注必填）' AFTER hours,
  ADD COLUMN deducted_hours DECIMAL(8,2) NOT NULL DEFAULT 0 COMMENT '被扣除的休息时长（自动模式）' AFTER calc_mode;

-- 历史数据：均为整段计时，标记为标准模式，避免口径被追溯改写
UPDATE overtime_records SET calc_mode = 'STANDARD', deducted_hours = 0 WHERE calc_mode = 'AUTO';
UPDATE leave_records SET calc_mode = 'STANDARD', deducted_hours = 0 WHERE calc_mode = 'AUTO';
