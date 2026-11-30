-- =============================================================
-- 调休管家 4.0 · 初始化种子（权限树 / 角色授权 / 配置项 / 初始公告）
-- 迭代版本：v1.00
-- =============================================================
USE tiaoxiu_v4;

-- ---------- 权限资源：菜单 ----------
INSERT INTO resources (code, name, type, parent_id, route, sort) VALUES
 ('dashboard',        '首页',            'MENU', NULL, 'dashboard',        10),
 ('my-balance',       '我的余额',        'MENU', NULL, 'my-balance',       20),
 ('my-overtime',      '我的加班',        'MENU', NULL, 'my-overtime',      21),
 ('my-leave',         '我的调休',        'MENU', NULL, 'my-leave',         22),
 ('appeal-overtime',  '申请补录·加班',   'MENU', NULL, 'appeal-overtime',  23),
 ('appeal-leave',     '申请补录·调休',   'MENU', NULL, 'appeal-leave',     24),
 ('my-applications',  '我的申请',        'MENU', NULL, 'my-applications',  30),
 ('messages',         '消息',            'MENU', NULL, 'messages',         31),
 ('approval',         '审批中心',        'MENU', NULL, 'approval',         40),
 ('ledger-overtime',  '加班台账',        'MENU', NULL, 'ledger-overtime',  41),
 ('ledger-leave',     '调休台账',        'MENU', NULL, 'ledger-leave',     42),
 ('all-staff',        '调休总览',        'MENU', NULL, 'all-staff',        50),
 ('stats',            '统计分析',        'MENU', NULL, 'stats',            51),
 ('holiday',          '节假日日历',      'MENU', NULL, 'holiday',          60),
 ('users',            '用户管理',        'MENU', NULL, 'users',            61),
 ('config',           '角色与权限',      'MENU', NULL, 'config',           62),
 ('audit',            '审计日志',        'MENU', NULL, 'audit',            63),
 ('syslog',           '系统日志',        'MENU', NULL, 'syslog',           64),
 ('profile',          '个人中心',        'MENU', NULL, 'profile',          70);

-- ---------- 权限资源：按钮（菜单下 5 个动作） ----------
INSERT INTO resources (code, name, type, parent_id, route, sort)
SELECT CONCAT(m.code, '.', a.act), a.label, 'ACTION', m.id, NULL, a.sort
FROM resources m
JOIN (
  SELECT 'view' AS act, '查看' AS label, 1 AS sort UNION ALL
  SELECT 'create', '新增', 2 UNION ALL
  SELECT 'update', '修改', 3 UNION ALL
  SELECT 'delete', '删除/作废', 4 UNION ALL
  SELECT 'export', '导出', 5
) a
WHERE m.type = 'MENU';

-- ---------- 权限资源：字段（可隐藏的敏感列） ----------
INSERT INTO resources (code, name, type, parent_id, route, sort)
SELECT CONCAT('field.', f.`mod`, '.', f.code), f.name, 'FIELD', m.id, NULL, 90 + f.sort
FROM (
  SELECT 'overtime' AS `mod`, 'clock' AS code, '打卡时间' AS name, 1 AS sort UNION ALL
  SELECT 'overtime', 'remark', '备注', 2 UNION ALL
  SELECT 'overtime', 'ratio',  '折算系数', 3 UNION ALL
  SELECT 'leave',    'remark', '备注', 1 UNION ALL
  SELECT 'user',     'email',  '邮箱', 1 UNION ALL
  SELECT 'user',     'phone',  '手机号', 2 UNION ALL
  SELECT 'user',     'balance','余额', 3
) f
JOIN resources m ON m.code = CASE f.`mod`
  WHEN 'overtime' THEN 'ledger-overtime'
  WHEN 'leave'    THEN 'ledger-leave'
  WHEN 'user'     THEN 'users' END;

-- ---------- 角色授权：管理员（全量） ----------
INSERT INTO role_resources (role_id, resource_id, can_view, can_create, can_update, can_delete, can_export)
SELECT r.id, s.id,
       CASE WHEN s.type = 'ACTION' THEN (s.code LIKE '%.view') ELSE 1 END,
       CASE WHEN s.type = 'ACTION' THEN (s.code LIKE '%.create') ELSE 0 END,
       CASE WHEN s.type = 'ACTION' THEN (s.code LIKE '%.update') ELSE 0 END,
       CASE WHEN s.type = 'ACTION' THEN (s.code LIKE '%.delete') ELSE 0 END,
       CASE WHEN s.type = 'ACTION' THEN (s.code LIKE '%.export') ELSE 0 END
FROM roles r JOIN resources s
WHERE r.code = 'ADMIN';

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

-- ---------- 系统配置项（补齐 4.0 新增规则参数） ----------
INSERT INTO system_config (`key`, `value`, label, description) VALUES
 ('overtime.min.workday', '2',  '工作日最低起算时长', '工作日加班低于该时长不予记录（小时）'),
 ('overtime.min.restday', '3',  '休息日最低起算时长', '休息日/节假日加班低于该时长不予记录（小时）'),
 ('overtime.ban.json',    '[[120,480],[750,840],[1080,1110]]', '加班禁用时段', '午休 12:30-14:00、晚休 18:00-18:30 不计入加班；02:00-08:00 不可申请'),
 ('leave.ban.json',       '[[0,540],[750,840],[1080,1440]]',  '调休禁用时段', '0:00-9:00、12:30-14:00、18:00-24:00 不可申请调休'),
 ('attachment.max.mb',    '15', '单张附件上限(MB)', '超出即拦截'),
 ('pwd.min.length',       '8',  '口令最小长度', '新口令规则校验'),
 ('balance.battery.ms',   '1200', '余额电量动画时长(ms)', '前端展示动画')
ON DUPLICATE KEY UPDATE `key` = `key`;

-- ---------- 初始公告（沿用原型两条） ----------
INSERT INTO announcements (title, body_html, scope_type, scope_json, sender_id, created_at) VALUES
 ('2026 年度调休规则调整通知',
  '<p>自 <b>2026-12-01</b> 起，调休计算规则调整如下：</p><ul><li>工作日加班<strong>满 2 小时</strong>起计入，低于 2 小时不予记录</li><li>节假日及周末加班<strong>满 3 小时</strong>计入</li><li>午休 <span style="color:#fb9017">12:30-14:00</span>、晚休 <span style="color:#fb9017">18:00-18:30</span> 不计入加班时间，特殊情况需在备注说明</li></ul><p>如遇疑问，请在「我的申请」中提交疑问，由管理员核对处理。</p>',
  'ALL', NULL, 1, '2026-11-24 10:00:00'),
 ('本周日（11-29）系统版本发布，凌晨停机 30 分钟',
  '<p>本周<b>周日 03:00-03:30</b> 发布 4.0 版本，期间接口不可用，请提前保存未提交的内容。</p>',
  'ALL', NULL, 1, '2026-11-25 16:20:00');
