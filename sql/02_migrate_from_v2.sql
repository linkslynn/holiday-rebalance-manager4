-- =============================================================
-- 调休管家 4.0 · 从 2.0 真实库迁移到 tiaoxiu_v4
-- 迭代版本：v1.00
-- 原则：2.0 库（adjustment_rest_management）只读，不做任何 DDL/DML；
--      迁移完成后由 04_verify.sql 逐表核对条数与金额。
-- =============================================================
USE tiaoxiu_v4;

SET @SRC = 'adjustment_rest_management';

-- ---------- 1. 部门 / 岗位字典 ----------
INSERT INTO departments (name, sort)
SELECT d.name, 0 FROM (
  SELECT DISTINCT department AS name FROM adjustment_rest_management.users
  WHERE department IS NOT NULL AND department <> ''
) d ORDER BY d.name;

INSERT INTO positions (name, sort)
SELECT p.name, 0 FROM (
  SELECT DISTINCT position AS name FROM adjustment_rest_management.users
  WHERE position IS NOT NULL AND position <> ''
) p ORDER BY p.name;

-- ---------- 2. 角色 ----------
INSERT INTO roles (id, code, name, description, builtin, sort, status)
SELECT id, code, name, description, IFNULL(builtin, 1), IFNULL(sort, 0), IFNULL(status, 'ACTIVE')
FROM adjustment_rest_management.roles;

-- ---------- 3. 用户 ----------
INSERT INTO users
  (id, username, password, name, email, phone, department, position,
   status, builtin, must_change_pwd, token_version, login_fail_count, login_locked_until, resigned_at, balance_frozen)
SELECT
  u.id, u.username, u.password, u.name, u.email, u.phone, u.department, u.position,
  CASE u.status WHEN 'DELETED' THEN 'RESIGNED' ELSE 'ACTIVE' END,
  IF(u.username = 'admin', 1, 0),
  IFNULL(u.must_change_pwd, 0),
  IFNULL(u.token_version, 0),
  IFNULL(u.login_fail_count, 0),
  u.login_locked_until,
  CASE WHEN u.status = 'DELETED' THEN u.updated_at ELSE NULL END,
  CASE WHEN u.status = 'DELETED' THEN 1 ELSE 0 END
FROM adjustment_rest_management.users u;

INSERT INTO user_roles (user_id, role_id)
SELECT user_id, role_id FROM adjustment_rest_management.user_roles;

-- ---------- 4. 节假日日历 ----------
INSERT INTO holidays (`date`, `type`, name, official_type, auto)
SELECT h.`date`, h.`type`, h.name, h.official_type, IFNULL(h.auto, 0)
FROM adjustment_rest_management.holidays h;

-- ---------- 5. 加班记录 ----------
-- 单号规则：OT + yyyyMMdd + 当日两位序号（仅内部用，界面不展示）
INSERT INTO overtime_records
  (biz_no, user_id, overtime_date, day_type, holiday_name, start_time, end_time, cross_day,
   clock_time, raw_hours, ratio, converted_hours, mode, source, status, remark, created_by,
   void_at, void_by, void_reason, dedupe_key, created_at, updated_at)
SELECT
  CONCAT('OT', DATE_FORMAT(o.`date`, '%Y%m%d'),
         LPAD(ROW_NUMBER() OVER (PARTITION BY o.`date` ORDER BY o.id), 2, '0')),
  o.user_id, o.`date`, o.day_type, o.holiday_name, o.start_time, o.end_time,
  CASE WHEN o.start_time IS NOT NULL AND o.end_time IS NOT NULL AND o.end_time <= o.start_time THEN 1 ELSE 0 END,
  o.clock_in_time,
  IFNULL(o.hours, 0), o.ratio, IFNULL(o.converted_hours, 0),
  CASE WHEN o.record_mode = 'MANUAL' THEN 'MANUAL' ELSE 'OVERTIME' END,
  CASE o.source WHEN 'import' THEN 'IMPORT' ELSE 'ADMIN' END,
  CASE o.status WHEN 'CONFIRMED' THEN 'NORMAL' ELSE 'VOID' END,
  o.remark, o.created_by,
  IF(o.status = 'CONFIRMED', NULL, o.updated_at),
  IF(o.status = 'CONFIRMED', NULL, o.created_by),
  IF(o.status = 'CONFIRMED', NULL, '2.0 历史作废'),
  CASE WHEN o.status = 'CONFIRMED' AND o.start_time IS NOT NULL
       THEN CONCAT(o.user_id, '|', o.`date`, '|', TIME_FORMAT(o.start_time, '%H:%i'))
       ELSE NULL END,
  IFNULL(o.created_at, NOW()), IFNULL(o.updated_at, NOW())
FROM adjustment_rest_management.overtime_records o;

-- ---------- 6. 调休使用记录 ----------
INSERT INTO leave_records
  (biz_no, user_id, use_date, start_time, end_time, hours, status, remark, source, created_by,
   void_at, void_by, void_reason, created_at, updated_at)
SELECT
  CONCAT('LV', DATE_FORMAT(l.use_date, '%Y%m%d'),
         LPAD(ROW_NUMBER() OVER (PARTITION BY l.use_date ORDER BY l.id), 2, '0')),
  l.user_id, l.use_date, IFNULL(l.start_time, '09:00:00'), IFNULL(l.end_time, '18:00:00'),
  IFNULL(l.hours, 0),
  CASE l.status WHEN 'VOID' THEN 'VOID' ELSE 'NORMAL' END,
  l.remark, 'ADMIN', l.created_by,
  l.void_at, l.void_by, l.void_reason,
  IFNULL(l.created_at, NOW()), IFNULL(l.updated_at, NOW())
FROM adjustment_rest_management.leave_usage_records l;

-- ---------- 7. 余额流水（按业务发生顺序重建，用于"我的余额"明细） ----------
DROP TEMPORARY TABLE IF EXISTS tmp_flow;
CREATE TEMPORARY TABLE tmp_flow (
  user_id BIGINT, biz_type VARCHAR(10), amount DECIMAL(8,2),
  ref_type VARCHAR(10), ref_no VARCHAR(24), ref_id BIGINT,
  remark VARCHAR(200), occurred_at DATETIME, seq INT
);

INSERT INTO tmp_flow
SELECT user_id, 'EARN', converted_hours, 'OT', biz_no, id, remark,
       TIMESTAMP(overtime_date, IFNULL(end_time, '23:59:59')), 1
FROM overtime_records WHERE status = 'NORMAL' AND converted_hours <> 0;

INSERT INTO tmp_flow
SELECT user_id, 'USE', -hours, 'LV', biz_no, id, remark,
       TIMESTAMP(use_date, end_time), 2
FROM leave_records WHERE status = 'NORMAL' AND hours <> 0;

INSERT INTO balance_logs (user_id, biz_type, amount, balance_after, ref_type, ref_no, ref_id, remark, created_at)
SELECT user_id, biz_type, amount,
       SUM(amount) OVER (PARTITION BY user_id ORDER BY occurred_at, seq, ref_id
                         ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW),
       ref_type, ref_no, ref_id, remark, occurred_at
FROM tmp_flow;

-- ---------- 8. 审计日志 ----------
INSERT INTO audit_logs (user_id, user_name, module, action, target, before_json, after_json, ip, created_at)
SELECT a.user_id, IFNULL(a.user_real_name, a.username), IFNULL(a.module, '系统'), IFNULL(a.action, 'INFO'),
       a.target, a.before_value, IFNULL(a.after_value, a.detail), a.ip, a.created_at
FROM adjustment_rest_management.audit_logs a;

-- ---------- 9. 系统配置 ----------
INSERT INTO system_config (`key`, `value`, label, description)
SELECT c.`key`, c.`value`,
       CASE c.`key`
         WHEN 'leave.ratio.workday' THEN '法定工作日加班折算比例'
         WHEN 'leave.ratio.rest'    THEN '法定休息日加班折算比例'
         WHEN 'overtime.dailyCap'   THEN '单日加班时长上限'
         WHEN 'overtime.period.am'  THEN '上午工作时段'
         WHEN 'overtime.period.pm'  THEN '下午工作时段'
         WHEN 'system.name'         THEN '系统名称'
         ELSE c.`key` END,
       c.description
FROM adjustment_rest_management.system_config c;

-- ---------- 10. 登录/登出会话日志（从 2.0 审计里抽 module=认证 的记录） ----------
INSERT INTO system_logs (user_id, username, name, event, ip, result, created_at)
SELECT a.user_id, a.username, a.user_real_name,
       CASE
         WHEN a.action LIKE '%登出%' THEN 'LOGOUT'
         WHEN a.action LIKE '%登录%' AND (a.result = 'FAIL' OR IFNULL(a.detail,'') LIKE '%失败%') THEN 'LOGIN_FAIL'
         WHEN a.action LIKE '%密码%' THEN 'CHANGE_PWD'
         ELSE 'LOGIN' END,
       a.ip,
       CASE WHEN a.result = 'FAIL' OR IFNULL(a.detail,'') LIKE '%失败%' THEN '失败' ELSE '成功' END,
       a.created_at
FROM adjustment_rest_management.audit_logs a
WHERE a.module = '认证';

-- ---------- 11. 补齐历史数据的余额冻结标记 ----------
UPDATE users SET balance_frozen = 1, resigned_at = IFNULL(resigned_at, NOW()) WHERE status = 'RESIGNED';
