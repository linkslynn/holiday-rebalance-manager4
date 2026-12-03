-- =============================================================
-- 调休管家 4.0 · v1.01 角色授权修复
-- 背景：v1.00 的测试脚本曾把 EMPLOYEE 的授权整体覆盖为「仅查看」，
--      导致员工无法提交补录（appeal-overtime.create 丢失）。
-- 处理：重建 CLERK / EMPLOYEE 两个内置角色的授权（ADMIN 不动）。
-- 幂等：可重复执行。
-- =============================================================
USE tiaoxiu_v4;

DELETE FROM role_resources
WHERE role_id IN (SELECT id FROM roles WHERE code IN ('CLERK', 'EMPLOYEE'));

-- ---------- 角色授权：录入员（台账/报表/日历可写，用户与配置不可见） ----------
INSERT INTO role_resources (role_id, resource_id, can_view, can_create, can_update, can_delete, can_export)
SELECT r.id, s.id, 1,
       CASE WHEN s.code IN ('ledger-overtime.create','ledger-leave.create','holiday.create') THEN 1 ELSE 0 END,
       CASE WHEN s.code IN ('ledger-overtime.update','ledger-leave.update','holiday.update','approval.update') THEN 1 ELSE 0 END,
       CASE WHEN s.code IN ('ledger-overtime.delete','ledger-leave.delete') THEN 1 ELSE 0 END,
       CASE WHEN s.code LIKE '%.export' AND s.code NOT LIKE 'syslog%' AND s.code NOT LIKE 'config%' THEN 1 ELSE 0 END
FROM roles r JOIN resources s
WHERE r.code = 'CLERK'
  AND s.code IN (
    'dashboard','dashboard.view',
    'approval','approval.view','approval.update',
    'ledger-overtime','ledger-overtime.view','ledger-overtime.create','ledger-overtime.update','ledger-overtime.delete','ledger-overtime.export',
    'ledger-leave','ledger-leave.view','ledger-leave.create','ledger-leave.update','ledger-leave.delete','ledger-leave.export',
    'all-staff','all-staff.view','all-staff.export',
    'stats','stats.view','stats.export',
    'holiday','holiday.view','holiday.create','holiday.update',
    'audit','audit.view',
    'messages','messages.view',
    'profile','profile.view',
    'field.overtime.clock','field.overtime.remark','field.overtime.ratio','field.leave.remark'
  );

-- ---------- 角色授权：普通员工（只看自己） ----------
INSERT INTO role_resources (role_id, resource_id, can_view, can_create, can_update, can_delete, can_export)
SELECT r.id, s.id, 1, 0, 0, 0, 0
FROM roles r JOIN resources s
WHERE r.code = 'EMPLOYEE'
  AND s.code IN (
    'dashboard','dashboard.view',
    'my-balance','my-balance.view',
    'my-overtime','my-overtime.view',
    'my-leave','my-leave.view',
    'appeal-overtime','appeal-overtime.view','appeal-overtime.create',
    'appeal-leave','appeal-leave.view','appeal-leave.create',
    'my-applications','my-applications.view',
    'messages','messages.view',
    'profile','profile.view'
  );

