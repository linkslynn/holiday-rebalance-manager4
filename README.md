# 调休管家 4.0

加班转调休一体化管理系统：加班按日类型自动折算为调休额度，调休使用同步扣减，员工可补录/提疑问，管理员逐条审批，全流程留痕。

前后端分离，内网单实例部署，面向 20–50 人规模团队。

---

## 功能一览

| 模块 | 能力 |
|---|---|
| 加班台账 | 录入/编辑/作废/还原、批量录入、Excel 导入导出、按日类型自动折算、跨天计算 |
| 调休台账 | 录入/编辑/作废/还原、余额校验（禁止透支）、导入导出 |
| 审批中心 | 补录审批、记录疑问处理、按日期/类型/状态筛选、一键跳转对应台账 |
| 员工自助 | 我的加班/调休、补录申请、对记录提疑问、余额流水、待审进度 |
| 消息公告 | 富文本公告、按角色/岗位/人员定向发布、已读统计、消息中心模糊搜索 |
| 统计分析 | 全员余额总览、岗位加班分布、月度趋势、Top 排行 |
| 系统设置 | 用户管理、角色与权限（模块×操作）、节假日日历、规则参数、审计/系统日志 |
| 数据安全 | JWT 滑动续期、接口限流、附件短时票据、公告 XSS 过滤、每日自动备份 |

## 业务规则（核心口径）

- **折算系数**：法定工作日/补班日 `0.5`，休息日/节假日 `1.0`（规则参数可调）。
- **工作日加班时段**：`09:00–18:00` 为正常上班时段不计加班，加班从 `18:30` 起算；`02:00–08:00` 全类型禁止申请。
- **时间粒度**：开始/结束以 **30 分钟** 为一跳；打卡时间按 1 分钟。
- **计算模式**：`自动` 扣除休息时段（12:30–14:00、18:00–18:30）；`标准` 按区间总时长、不扣除，备注必填。
- **跨天**：允许跨零点，仅计算时长与折算，日期与日类型绑定开始日。
- **最低起算**：工作日 < 2h、休息日 < 3h 不计入（可配）。
- **余额**：任何角色都不允许透支，录入/编辑/补录/审批/导入全链路拦截。
- **来源标识**：`-1 作废 / 0 正常录入 / 1 补录 / 2 导入`，台账可点击回溯原审批单。

## 技术栈

| 层 | 选型 |
|---|---|
| 后端 | Java 17、Spring Boot 3.3.5、Spring JDBC（NamedParameter） |
| 数据库 | MySQL 8.x，utf8mb4，11 个外键约束 |
| 前端 | Vue 3 + Vite 6 + Vue Router，无 UI 框架（自建组件与设计变量） |
| 鉴权 | JWT（HS256）+ 权限拦截器 + 前端路由守卫 |
| 图表 | 自绘 SVG（柱状/折线/环形），无第三方图表库 |

## 目录结构

```
backend/                Spring Boot 后端（端口 8620）
  src/main/java/com/tiaoxiu/v4/
    controller/         接口层（按业务模块拆分）
    service/            业务逻辑（加班/调休/审批/疑问/权限/备份…）
    security/           JWT、权限拦截、限流
    common/             统一响应、异常处理、分页、HTML 过滤
  src/main/resources/application.yml
frontend/               Vue 3 前端（开发端口 8621）
  src/views/            页面
  src/components/       通用组件（时间选择、富文本、穿梭选择、图表…）
  src/styles/           设计变量与主题
sql/                    建表与迁移脚本（01 → 07 顺序执行）
tests/                  接口回归与页面冒烟脚本
```

## 快速开始

### 1. 初始化数据库

```bash
mysql -uroot -p < sql/01_schema.sql              # 建库建表（内含 DROP DATABASE，仅初始化用）
mysql -uroot -p < sql/03_seed.sql                # 权限资源与基础配置
mysql -uroot -p < sql/04_v1.01_calc_mode.sql
mysql -uroot -p < sql/05_perms_repair.sql
mysql -uroot -p < sql/06_fix_leave_raw_hours.sql
mysql -uroot -p < sql/07_v1.02_foreign_keys.sql  # 外键与孤儿数据清理
```

> `02_migrate_from_v2.sql` 仅用于从 2.0 旧库迁移，全新部署跳过。

### 2. 启动后端

```bash
cd backend
mvn spring-boot:run
# 或 java -jar target/tiaoxiu-v4-backend.jar --server.port=8620
```

### 3. 启动前端

```bash
cd frontend
npm install
npm run dev        # http://localhost:8621
```

浏览器请用 `localhost`（Vite 在 Windows 上只监听 localhost 的 IPv6 解析）。

## 环境变量

| 变量 | 默认 | 说明 |
|---|---|---|
| `DB_NAME` | `tiaoxiu_v4` | 数据库名 |
| `DB_USERNAME` / `DB_PASSWORD` | `root` / `root` | 数据库账号 |
| `JWT_SECRET` | 内置开发密钥 | **生产必须替换** |
| `ATTACH_DIR` | `backend/data/attachments` | 附件存储目录 |
| `BACKUP_DIR` | `D:/Users/33284/Downloads/TXGJ-Backup` | 备份输出目录 |
| `MYSQLDUMP` | `D:/tools/mysql/bin/mysqldump.exe` | 备份工具路径 |

## 角色与权限

| 角色 | 可见范围 |
|---|---|
| 管理员（ADMIN） | 全部模块；用户/角色/配置/日志 |
| 录入员（CLERK） | 台账、审批、报表、日历；不含用户与配置 |
| 普通员工（EMPLOYEE） | 仅本人数据；补录、疑问、消息 |

权限按「模块 → 查看/新增/编辑/删除/导出」位存储于 `role_resources`，前端菜单与后端拦截共用同一份配置。

## 备份与恢复

- 每日 **13:00** 自动全量备份（数据库 + 附件），服务启动时若当日无备份会补一次。
- 产物按日期分目录：`TXGJ-Backup/2026-12-04/{sql, attachments_*.zip}`，保留 **30 天**。
- 手动触发：`POST /api/admin/backup/run`（管理员），或运行 `TXGJ-Backup/backup-db.bat`（应急）。

恢复：

```bash
mysql -uroot -p tiaoxiu_v4 < TXGJ-Backup/2026-12-04/tiaoxiu_v4_xxx.sql
# 附件解压回 ATTACH_DIR
```

## 测试

```bash
python tests/full-suite.py http://localhost:8620     # 39 项接口断言（三角色 × 全模块）
python tests/regression-pages.py                     # 44 条页面接口回归
python tests/ui-console-check.py <token> admin       # 13 个管理员页面脚本异常检查
```

测试依赖三个账号：`admin`、`luruyuan`（录入员）、`test_emp`（员工）。

## 版本

- **v1.00** 初始版本：台账、审批、统计、权限基础能力
- **v1.01** 计算模式（自动/标准）、日历、消息、日志
- **v1.02** 加班时段收紧、余额全链路校验、来源字段、角色管理重做、附件票据、限流、滑动续期、每日备份、外键约束

详细需求、设计与测试报告见内部文档库（不在本仓库）。
