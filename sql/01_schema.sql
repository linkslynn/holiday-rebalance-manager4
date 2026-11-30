-- =============================================================
-- 调休管家 4.0 · 数据库结构（全新库 tiaoxiu_v4）
-- 迭代版本：v1.00
-- 说明：2.0 真实库 adjustment_rest_management 全程只读，本库为 4.0 独立数据空间。
--      命名规约：表名 snake_case 复数；金额/时长 DECIMAL(8,2)；时间戳 DATETIME。
-- =============================================================

DROP DATABASE IF EXISTS tiaoxiu_v4;
CREATE DATABASE tiaoxiu_v4 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE tiaoxiu_v4;

-- ---------- 组织：部门 / 岗位字典（支撑报表分组与"新增岗位"适配） ----------
CREATE TABLE departments (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  name        VARCHAR(60)  NOT NULL,
  sort        INT          NOT NULL DEFAULT 0,
  active      TINYINT(1)   NOT NULL DEFAULT 1,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_dept_name (name)
) ENGINE=InnoDB COMMENT='部门字典';

CREATE TABLE positions (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  name        VARCHAR(60)  NOT NULL,
  sort        INT          NOT NULL DEFAULT 0,
  active      TINYINT(1)   NOT NULL DEFAULT 1,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_pos_name (name)
) ENGINE=InnoDB COMMENT='岗位字典（报表按岗位聚合的依据）';

-- ---------- 账号 ----------
CREATE TABLE users (
  id                 BIGINT       NOT NULL AUTO_INCREMENT,
  username           VARCHAR(40)  NOT NULL,
  password           VARCHAR(100) NOT NULL COMMENT 'BCrypt',
  name               VARCHAR(60)  NOT NULL,
  email              VARCHAR(120) DEFAULT NULL,
  phone              VARCHAR(40)  DEFAULT NULL,
  department         VARCHAR(60)  DEFAULT NULL,
  position           VARCHAR(60)  DEFAULT NULL,
  hire_date          DATE         DEFAULT NULL,
  status             VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE 正常 / DISABLED 禁用 / RESIGNED 已离职',
  must_change_pwd    TINYINT(1)   NOT NULL DEFAULT 0,
  builtin            TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '内置管理员 admin，仅允许改邮箱',
  token_version      BIGINT       NOT NULL DEFAULT 0 COMMENT '改密/禁用后自增，使旧令牌失效',
  login_fail_count   INT          NOT NULL DEFAULT 0,
  login_locked_until DATETIME     DEFAULT NULL,
  resigned_at        DATETIME     DEFAULT NULL,
  balance_frozen     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '离职后余额冻结，不参与运算',
  created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_users_username (username),
  KEY idx_users_dept (department),
  KEY idx_users_pos (position),
  KEY idx_users_status (status)
) ENGINE=InnoDB COMMENT='账号（管理员不参与余额统计）';

CREATE TABLE roles (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  code        VARCHAR(40)  NOT NULL,
  name        VARCHAR(60)  NOT NULL,
  description VARCHAR(200) DEFAULT NULL,
  builtin     TINYINT(1)   NOT NULL DEFAULT 1,
  sort        INT          NOT NULL DEFAULT 0,
  status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_roles_code (code)
) ENGINE=InnoDB COMMENT='角色';

CREATE TABLE user_roles (
  id      BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_role (user_id, role_id),
  KEY idx_ur_role (role_id)
) ENGINE=InnoDB COMMENT='用户-角色';

-- ---------- 权限：模块 / 按钮 / 字段 三级，按角色授权 ----------
CREATE TABLE resources (
  id        BIGINT       NOT NULL AUTO_INCREMENT,
  code      VARCHAR(80)  NOT NULL COMMENT '如 ledger.overtime / ledger.overtime.create / field.overtime.remark',
  name      VARCHAR(80)  NOT NULL,
  type      VARCHAR(20)  NOT NULL COMMENT 'MENU 菜单 / ACTION 按钮 / FIELD 字段',
  parent_id BIGINT       DEFAULT NULL,
  route     VARCHAR(80)  DEFAULT NULL COMMENT '前端路由 key',
  sort      INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_res_code (code),
  KEY idx_res_parent (parent_id)
) ENGINE=InnoDB COMMENT='权限资源（菜单/按钮/字段）';

CREATE TABLE role_resources (
  id          BIGINT     NOT NULL AUTO_INCREMENT,
  role_id     BIGINT     NOT NULL,
  resource_id BIGINT     NOT NULL,
  can_view    TINYINT(1) NOT NULL DEFAULT 0,
  can_create  TINYINT(1) NOT NULL DEFAULT 0,
  can_update  TINYINT(1) NOT NULL DEFAULT 0,
  can_delete  TINYINT(1) NOT NULL DEFAULT 0,
  can_export  TINYINT(1) NOT NULL DEFAULT 0,
  field_scope VARCHAR(200) DEFAULT NULL COMMENT '字段级范围，如 remark,clockTime',
  PRIMARY KEY (id),
  UNIQUE KEY uk_role_res (role_id, resource_id)
) ENGINE=InnoDB COMMENT='角色-资源授权（含字段级）';

-- ---------- 日历 ----------
CREATE TABLE holidays (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  `date`        DATE        NOT NULL,
  `type`        VARCHAR(20) NOT NULL COMMENT 'WORKDAY 法定工作日 / RESTDAY 休息日 / HOLIDAY 法定节假日 / MAKEUP 补班日',
  name          VARCHAR(60) DEFAULT NULL COMMENT '节假日名称，如 国庆节',
  official_type VARCHAR(20) DEFAULT NULL COMMENT '导入来源的原始类型（LEGAL 等历史值）',
  auto          TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '是否系统按周末自动生成',
  updated_by    BIGINT      DEFAULT NULL,
  updated_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_holiday_date (`date`),
  KEY idx_holiday_type (`type`)
) ENGINE=InnoDB COMMENT='节假日日历：加班折算系数与调休可申请日的唯一依据';

-- ---------- 加班 ----------
CREATE TABLE overtime_records (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  biz_no          VARCHAR(24)  NOT NULL COMMENT 'OT+日期+序号，仅内部使用，界面不展示',
  user_id         BIGINT       NOT NULL,
  overtime_date   DATE         NOT NULL,
  day_type        VARCHAR(20)  NOT NULL,
  holiday_name    VARCHAR(60)  DEFAULT NULL,
  start_time      TIME         DEFAULT NULL,
  end_time        TIME         DEFAULT NULL,
  cross_day       TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '结束时间落在次日（跨零点连续加班）',
  clock_time      TIME         DEFAULT NULL COMMENT '打卡时间，仅记录不参与计算',
  raw_hours       DECIMAL(8,2) NOT NULL DEFAULT 0 COMMENT '原始加班时长',
  ratio           DECIMAL(4,2) DEFAULT NULL COMMENT '折算系数；MANUAL 模式为空',
  converted_hours DECIMAL(8,2) NOT NULL DEFAULT 0 COMMENT '折算后时长',
  mode            VARCHAR(20)  NOT NULL DEFAULT 'OVERTIME' COMMENT 'OVERTIME 加班转休 / MANUAL 其他转休（手工填时长）',
  source          VARCHAR(20)  NOT NULL DEFAULT 'ADMIN' COMMENT 'ADMIN 代录 / APPEAL 补录采纳 / IMPORT 导入',
  status          VARCHAR(20)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL 正常 / VOID 已作废',
  remark          VARCHAR(500) DEFAULT NULL,
  appeal_id       BIGINT       DEFAULT NULL COMMENT '溯源：由哪条补录生成',
  dispute_id      BIGINT       DEFAULT NULL COMMENT '溯源：由哪条疑问更正/生成',
  created_by      BIGINT       DEFAULT NULL,
  void_at         DATETIME     DEFAULT NULL,
  void_by         BIGINT       DEFAULT NULL,
  void_reason     VARCHAR(200) DEFAULT NULL,
  restored_at     DATETIME     DEFAULT NULL,
  restored_by     BIGINT       DEFAULT NULL,
  restore_reason  VARCHAR(200) DEFAULT NULL,
  dedupe_key      VARCHAR(120) DEFAULT NULL COMMENT 'NORMAL 时=（user|date|start）唯一；VOID 置 NULL 以放行重新录入',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ot_biz_no (biz_no),
  UNIQUE KEY uk_ot_dedupe (dedupe_key),
  KEY idx_ot_user_date (user_id, overtime_date),
  KEY idx_ot_date (overtime_date),
  KEY idx_ot_status (status)
) ENGINE=InnoDB COMMENT='加班记录（折算后即为可调休额度来源）';

-- ---------- 调休使用 ----------
CREATE TABLE leave_records (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  biz_no       VARCHAR(24)  NOT NULL,
  user_id      BIGINT       NOT NULL,
  use_date     DATE         NOT NULL,
  start_time   TIME         NOT NULL,
  end_time     TIME         NOT NULL,
  hours        DECIMAL(8,2) NOT NULL,
  status       VARCHAR(20)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL / VOID',
  remark       VARCHAR(500) DEFAULT NULL,
  source       VARCHAR(20)  NOT NULL DEFAULT 'ADMIN' COMMENT 'ADMIN / APPEAL / IMPORT',
  appeal_id    BIGINT       DEFAULT NULL,
  dispute_id   BIGINT       DEFAULT NULL,
  created_by   BIGINT       DEFAULT NULL,
  void_at      DATETIME     DEFAULT NULL,
  void_by      BIGINT       DEFAULT NULL,
  void_reason  VARCHAR(200) DEFAULT NULL,
  restored_at  DATETIME     DEFAULT NULL,
  restored_by  BIGINT       DEFAULT NULL,
  restore_reason VARCHAR(200) DEFAULT NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_lv_biz_no (biz_no),
  KEY idx_lv_user_date (user_id, use_date),
  KEY idx_lv_status (status)
) ENGINE=InnoDB COMMENT='调休使用记录';

-- ---------- 余额流水（发生制，用于"我的余额"明细与对账） ----------
CREATE TABLE balance_logs (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  user_id       BIGINT       NOT NULL,
  biz_type      VARCHAR(10)  NOT NULL COMMENT 'EARN 折算入账 / USE 调休扣减 / ADJUST 人工调整',
  amount        DECIMAL(8,2) NOT NULL COMMENT '正数入账，负数扣减',
  balance_after DECIMAL(8,2) NOT NULL,
  ref_type      VARCHAR(10)  DEFAULT NULL COMMENT 'OT / LV / SYS',
  ref_no        VARCHAR(24)  DEFAULT NULL,
  ref_id        BIGINT       DEFAULT NULL,
  remark        VARCHAR(200) DEFAULT NULL,
  operator_id   BIGINT       DEFAULT NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_bl_user_time (user_id, created_at),
  KEY idx_bl_ref (ref_type, ref_id)
) ENGINE=InnoDB COMMENT='余额流水';

-- ---------- 员工补录申请（加班 / 调休 两类） ----------
CREATE TABLE appeals (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  biz_no        VARCHAR(24)  NOT NULL COMMENT 'AP+日期+序号',
  kind          VARCHAR(10)  NOT NULL COMMENT 'OT 加班补录 / LV 调休补录',
  user_id       BIGINT       NOT NULL,
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED/CONFLICT/WITHDRAWN',
  payload       JSON         NOT NULL COMMENT '申请单全部字段（日期/时段/时长/备注等）',
  attachment_count INT       NOT NULL DEFAULT 0,
  reviewer_id   BIGINT       DEFAULT NULL,
  review_remark VARCHAR(500) DEFAULT NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  reviewed_at   DATETIME     DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ap_biz_no (biz_no),
  KEY idx_ap_status (status),
  KEY idx_ap_user (user_id)
) ENGINE=InnoDB COMMENT='员工补录申请';

-- ---------- 记录疑问（字段级修正） ----------
CREATE TABLE disputes (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  biz_no        VARCHAR(24)  NOT NULL COMMENT 'DP+日期+序号',
  target_type   VARCHAR(10)  NOT NULL COMMENT 'OT / LV',
  target_id     BIGINT       NOT NULL,
  target_no     VARCHAR(24)  DEFAULT NULL,
  user_id       BIGINT       NOT NULL,
  reason_type   VARCHAR(20)  NOT NULL COMMENT 'DURATION 时长不符 / DATE 日期不符 / RATIO 折算系数有误 / NOT_MINE 该记录不是我 / OTHER 其他',
  remark        VARCHAR(500) DEFAULT NULL,
  proposed      JSON         DEFAULT NULL COMMENT '按疑问类型提交的修正值（仅允许改对应字段）',
  attachment_count INT       NOT NULL DEFAULT 0,
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ACCEPTED/REJECTED/WITHDRAWN',
  reviewer_id   BIGINT       DEFAULT NULL,
  review_remark VARCHAR(500) DEFAULT NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  reviewed_at   DATETIME     DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_dp_biz_no (biz_no),
  KEY idx_dp_status (status),
  KEY idx_dp_target (target_type, target_id),
  KEY idx_dp_user (user_id)
) ENGINE=InnoDB COMMENT='记录疑问（时长/日期/系数/不是我的/其他）';

-- ---------- 附件 ----------
CREATE TABLE attachments (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  biz_type    VARCHAR(20)  NOT NULL COMMENT 'APPEAL / DISPUTE / ANNOUNCEMENT',
  biz_id      BIGINT       DEFAULT NULL,
  file_name   VARCHAR(200) NOT NULL,
  stored_name VARCHAR(200) NOT NULL,
  mime        VARCHAR(100) DEFAULT NULL,
  size_bytes  BIGINT       NOT NULL DEFAULT 0,
  uploader_id BIGINT       DEFAULT NULL,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_att_biz (biz_type, biz_id)
) ENGINE=InnoDB COMMENT='业务附件（单张 ≤15MB，支持 jpg/png/pdf）';

-- ---------- 通知公告 + 已读 ----------
CREATE TABLE announcements (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  title      VARCHAR(200) NOT NULL,
  body_html  MEDIUMTEXT   NOT NULL COMMENT '富文本正文，可含图片',
  scope_type VARCHAR(20)  NOT NULL DEFAULT 'ALL' COMMENT 'ALL 全体 / ROLE 角色 / POSITION 岗位 / USER 指定人',
  scope_json VARCHAR(500) DEFAULT NULL COMMENT '命中的角色码/岗位名/用户ID 数组',
  sender_id  BIGINT       NOT NULL,
  status     VARCHAR(20)  NOT NULL DEFAULT 'PUBLISHED',
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_ann_time (created_at)
) ENGINE=InnoDB COMMENT='通知公告';

CREATE TABLE announcement_reads (
  id              BIGINT   NOT NULL AUTO_INCREMENT,
  announcement_id BIGINT   NOT NULL,
  user_id         BIGINT   NOT NULL,
  read_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ann_read (announcement_id, user_id)
) ENGINE=InnoDB COMMENT='公告已读回执';

-- ---------- 个人消息（审批结果、系统通知） ----------
CREATE TABLE notifications (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  user_id    BIGINT       NOT NULL,
  type       VARCHAR(30)  NOT NULL COMMENT 'APPEAL_RESULT / DISPUTE_RESULT / SYSTEM / ANNOUNCEMENT',
  title      VARCHAR(200) NOT NULL,
  content    VARCHAR(1000) DEFAULT NULL,
  link       VARCHAR(80)  DEFAULT NULL COMMENT '点击跳转路由',
  ref_no     VARCHAR(24)  DEFAULT NULL COMMENT '关联单号',
  read_at    DATETIME     DEFAULT NULL,
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_ntf_user (user_id, read_at),
  KEY idx_ntf_time (created_at)
) ENGINE=InnoDB COMMENT='个人消息';

-- ---------- 日志 ----------
CREATE TABLE audit_logs (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  user_id     BIGINT       DEFAULT NULL,
  user_name   VARCHAR(60)  DEFAULT NULL,
  module      VARCHAR(40)  NOT NULL COMMENT '模块，如 加班记录 / 用户信息',
  action      VARCHAR(20)  NOT NULL COMMENT 'CREATE/UPDATE/DELETE/VOID/RESTORE/APPROVE/REJECT',
  target      VARCHAR(120) DEFAULT NULL,
  before_json TEXT         DEFAULT NULL,
  after_json  TEXT         DEFAULT NULL,
  ip          VARCHAR(64)  DEFAULT NULL,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_audit_time (created_at),
  KEY idx_audit_module (module)
) ENGINE=InnoDB COMMENT='审计日志：谁改了什么';

CREATE TABLE system_logs (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  user_id    BIGINT       DEFAULT NULL,
  username   VARCHAR(40)  DEFAULT NULL,
  name       VARCHAR(60)  DEFAULT NULL,
  event      VARCHAR(30)  NOT NULL COMMENT 'LOGIN/LOGOUT/LOGIN_FAIL/CHANGE_PWD/LOCK',
  ip         VARCHAR(64)  DEFAULT NULL,
  user_agent VARCHAR(300) DEFAULT NULL,
  result     VARCHAR(60)  DEFAULT NULL,
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_syslog_time (created_at),
  KEY idx_syslog_event (event)
) ENGINE=InnoDB COMMENT='系统日志：会话事件（登录/登出）';

CREATE TABLE system_config (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  `key`       VARCHAR(60)  NOT NULL,
  `value`     TEXT         NOT NULL,
  label       VARCHAR(80)  DEFAULT NULL,
  description VARCHAR(200) DEFAULT NULL,
  updated_by  BIGINT       DEFAULT NULL,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_cfg_key (`key`)
) ENGINE=InnoDB COMMENT='系统配置';
