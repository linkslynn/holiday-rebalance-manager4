# 调休管家 4.0

加班转调休一体化管理系统：加班按日类型自动折算为调休额度，调休使用同步扣减，员工可补录/提疑问，管理员逐条审批，全流程留痕。

前后端分离，内网单实例部署，面向 20–50 人规模团队。当前版本 **v1.04**。

---

## 功能一览

| 模块 | 能力 |
|---|---|
| 加班台账 | 录入/编辑/作废/还原、批量录入、Excel 导入导出、按日类型自动折算、跨天计算、部门列显隐、多条件筛选 |
| 调休台账 | 录入/编辑/作废/还原、余额校验（禁止透支）、导入导出、时段/时长/来源筛选 |
| 调休总览 | 全员余额列表、姓名模糊/部门/岗位/日期区间组合查询、五列多字段排序（可叠加） |
| 审批中心 | 补录审批、记录疑问处理、按日期/类型/状态筛选、一键跳转对应台账 |
| 员工自助 | 我的加班/调休、补录申请、对记录提疑问、台账记录（余额流水）、待审进度 |
| 消息公告 | 富文本公告、按角色/岗位/人员定向发布、附件（任意常见文件 ≤15MB）、已读统计 |
| 统计分析 | 余额与消耗占比、调休余额排名、岗位余额占比、岗位加班分布、月度趋势 |
| 系统设置 | 用户管理、角色与权限（模块×操作）、节假日日历、规则参数、审计/系统日志 |
| 数据安全 | JWT 滑动续期、接口限流、附件短时票据、危险文件拦截、公告 XSS 过滤、每日自动备份 |

---

## 业务规则（核心口径）

理解这套系统的关键，是分清**「禁止申请」**和**「扣除时长」**两种时段语义——它们共用同一份配置，由时间段位置决定含义。

### 折算

| 日类型 | 折算系数 | 最低起算 |
|---|---|---|
| 法定工作日 / 补班日 | `0.5`（1 小时加班 → 0.5 小时调休） | 2 小时 |
| 法定休息日 / 法定节假日 | `1.0`（1:1） | 3 小时 |

系数与起算时长均可在「规则参数」中调整，保存后对**新录入与新重算**生效，历史记录不自动重算（需在节假日日历中触发重算）。

### 加班时段（`overtime.ban.json`）

默认 `[[120,480],[750,840],[1080,1110]]`：

| 区间 | 语义 | 说明 |
|---|---|---|
| 02:00–08:00 | **禁止申请** | 结束时间 ≤ 09:00 的段视为凌晨禁申请段 |
| 12:30–14:00 | **扣除休息** | 午休不计入加班时长 |
| 18:00–18:30 | **扣除休息** | 晚休不计入加班时长 |

判定规则：**结束时间 ≤ 09:00 的段 → 禁申请；其余段 → 从时长中扣除**。

### 调休时段（`leave.ban.json`）

默认 `[[0,540],[750,840],[1080,1440]]`：

| 区间 | 语义 |
|---|---|
| 00:00–09:00、18:00–24:00 | **禁止申请** |
| 12:30–14:00 | **扣除**（09:00–18:00 记 7.5 小时） |

判定规则：**落在 12:00–15:00 的段 → 扣除；其余段 → 禁申请**。

### 其他口径

- **时间粒度**：加班/调休开始与结束以 **30 分钟**为一跳，打卡时间按 1 分钟。
- **计算模式**：`自动` 扣除休息时段；`标准` 按区间总时长、不扣除，备注必填。
- **跨天**：允许跨零点，时长与折算按实际区间计算，日类型绑定开始日。
- **余额**：任何角色都不允许透支，录入/编辑/补录/审批/导入全链路拦截。
- **来源标识**：`-1 作废 / 0 正常录入 / 1 补录 / 2 导入`，台账可点击回溯原审批单。
- **在职口径**：离职（`RESIGNED`）与禁用（`DISABLED`）账号**不参与**统计、总览与余额排名，也不出现在用户管理默认列表。

---

## 技术栈

| 层 | 选型 |
|---|---|
| 后端 | Java 17、Spring Boot 3.3.5、Spring JDBC（NamedParameterJdbcTemplate，手写 SQL） |
| 数据库 | MySQL 8.0，utf8mb4，**29 张表**，外键约束，无 ORM |
| 前端 | Vue 3.5 + Vite 6 + Vue Router 4，**无 UI 组件库**（自建组件与设计令牌） |
| 状态管理 | 自研 `reactive` store（无 Pinia/Vuex） |
| 鉴权 | JWT（HS256）+ 权限拦截器 + 前端路由守卫 |
| 图表 | 手写 SVG（柱状 / 折线 / 环形），无第三方图表库 |
| 路由模式 | **hash 模式**（`createWebHashHistory`），刷新不 404，部署零配置 |

---

## 目录结构

```
backend/                          Spring Boot 后端（端口 8620）
  src/main/java/com/tiaoxiu/v4/
    controller/                   接口层（14 个 Controller，按业务拆分）
    service/                      业务逻辑（加班/调休/审批/疑问/权限/备份/日历重算…）
    security/                     JWT、权限拦截、限流
    common/                       统一响应、异常、分页、HTML 过滤
  src/main/resources/application.yml
frontend/                         Vue 3 前端（开发端口 8621）
  src/views/                      页面（21 个）
  src/components/                 通用组件
    TabsBar.vue                   多标签页 + 右键菜单
    InfoTooltip.vue               统一 ⓘ 浮层（Teleport + fixed）
    DateRangePicker.vue           日期区间选择器（双月 + 快捷项）
    BarChart/LineChart/DonutChart 手写 SVG 图表
    Modal / Pager / MultiPicker 等基础组件
  src/store/
    index.js                      全局状态（用户、权限、主题、meta）
    tabs.js                       标签页状态 + sessionStorage 持久化
  src/styles/proto.css            设计令牌（颜色/间距/字号/层级 z-index）
  src/router/index.js             路由与守卫
sql/                              建表与迁移（01 → 09 顺序执行）
tests/                            接口回归与页面冒烟脚本
```

---

## 前端架构要点（二次开发必读）

### 多标签页 + 状态缓存

- 路由变化 → `openTab(path, title)` 登记并激活标签；标签列表存 `sessionStorage['tx4.tabs.v1']`，F5 不丢。
- `<router-view>` 外包 `<keep-alive :max="12">`，`key = path + '#' + versionOf(path)`。
- **局部刷新**：`refreshTab(path)` 让版本号 +1 → key 变化 → 该页重建，其他页缓存不受影响（禁止用 `location.reload()`）。
- 401 或退出登录时调用 `resetTabs()` 清空内存与 storage。

### 浮层层级规范（`proto.css`）

```css
--z-base: 0;      /* 内容 */
--z-sticky: 20;   /* 吸顶表头 */
--z-header: 60;   /* 顶栏 */
--z-tabs: 70;     /* 标签栏基准（实际实现用 1000） */
--z-pop: 300;     /* 下拉 */
--z-modal: 500;   /* 弹窗 */
--z-toast: 800;   /* 提示 */
--z-float: 9999;  /* 气泡/图表 Tooltip/用户菜单：永远最顶 */
```

所有浮层必须 `Teleport to="body"` + `position: fixed` + `getBoundingClientRect()` 定位，并做边缘翻转。

### 图表交互

- 折线图：`mousemove` 每帧（rAF）跟随鼠标，十字线吸附最近数据点；直线段绘制避免贝塞尔过冲。
- 环形图：**不用 path 的 mouseenter/mouseleave**，改为整块 SVG 上极坐标判定（半径 + 角度），彻底避免扇区缩放导致的命中抖动。
- 所有图表中心文字/装饰必须 `pointer-events: none`。

### 统一信息提示

```vue
<PageHead title="加班台账">
  <template #title-extra>
    <InfoTooltip content="规则说明…" :max-width="320" />
  </template>
</PageHead>
```

**禁止**在页面标题下平铺长段说明文字，也**禁止**给触发元素加原生 `title` 属性（会与自定义气泡同时弹出）。

---

## 常见坑（开发时务必规避）

| 现象 | 原因 | 正确做法 |
|---|---|---|
| 吸顶栏随页面滚走 | sticky 元素自身设了 `overflow: hidden` | sticky 元素保持 `overflow: visible`，横向滚动交给内层 |
| 悬停出现白色原生提示 | DOM 上残留 `title="..."` 或 SVG `<title>` | 全部删除，统一用自定义浮层 |
| 提示框飘到左上角 | 用 `position: absolute` 相对父容器 | Teleport + fixed + 触发元素 rect |
| 图表 Tooltip 固定不动 | 只在 hover 索引变化时定位 | `mousemove` 里每帧更新坐标 |
| 环形图疯狂闪烁 | 用 path 事件 + 放大高亮 | 极坐标命中 + CSS transform |
| 深层链接 404 | 切 history 模式未配后端 fallback | 保持 hash 模式，或后端补 SPA fallback |
| 配置改了不生效 | 代码里硬编码，或缓存未清 | 统一走 `ConfigService`，改后清缓存 |

---

## 快速开始

### 1. 初始化数据库（按顺序）

```bash
mysql -uroot -p < sql/01_schema.sql                # 建库建表（内含 DROP DATABASE，仅初始化用）
mysql -uroot -p < sql/03_seed.sql                  # 权限资源与基础配置
mysql -uroot -p < sql/04_v1.01_calc_mode.sql       # 计算模式字段
mysql -uroot -p < sql/05_perms_repair.sql          # 权限修复
mysql -uroot -p < sql/06_fix_leave_raw_hours.sql   # 调休原始时长修正
mysql -uroot -p < sql/07_v1.02_foreign_keys.sql    # 外键与孤儿数据清理
mysql -uroot -p < sql/08_v1.03_calendar.sql        # 日历相关字段（v1.03）
mysql -uroot -p < sql/09_rebuild_balance_logs.sql  # 余额流水重建（v1.03）
```

> `02_migrate_from_v2.sql` 仅用于从 2.0 旧库迁移，全新部署跳过。

### 2. 启动后端

```bash
cd backend
mvn spring-boot:run
# 或：java -jar target/tiaoxiu-v4-backend.jar --server.port=8620
```

### 3. 启动前端

```bash
cd frontend
npm install
npm run dev        # http://localhost:8621
```

浏览器请用 `localhost`（Vite 在 Windows 上可能只监听 localhost 的 IPv6 解析）。

---

## 规则参数（`system_config`）

| Key | 默认值 | 含义 | 生效方式 |
|---|---|---|---|
| `system.name` | 调休管家 | 系统显示名 | 刷新页面 |
| `leave.ratio.workday` | `0.5` | 工作日/补班日加班折算比例 | 立即生效（新录入/重算） |
| `leave.ratio.rest` | `1` | 休息日/节假日折算比例 | 立即生效 |
| `overtime.min.workday` | `2` | 工作日最低起算（小时） | 立即生效 |
| `overtime.min.restday` | `3` | 休息日最低起算（小时） | 立即生效 |
| `overtime.ban.json` | `[[120,480],[750,840],[1080,1110]]` | 加班禁申请/扣除时段（分钟） | 立即生效 |
| `leave.ban.json` | `[[0,540],[750,840],[1080,1440]]` | 调休禁申请/扣除时段（分钟） | 立即生效 |
| `attachment.max.mb` | `15` | 单个附件上限（MB） | 立即生效 |
| `pwd.min.length` | `8` | 新口令最小长度 | 立即生效 |
| `balance.battery.ms` | `1200` | 余额电量动画时长（ms） | 刷新页面 |

> 时间格式为「距 00:00 的分钟数」，如 `750` = 12:30，`1080` = 18:00。

---

## 环境变量

| 变量 | 默认 | 说明 |
|---|---|---|
| `DB_NAME` | `tiaoxiu_v4` | 数据库名 |
| `DB_USERNAME` / `DB_PASSWORD` | `root` / `root` | 数据库账号 |
| `JWT_SECRET` | 内置开发密钥 | **生产必须替换** |
| `ATTACH_DIR` | `backend/data/attachments` | 附件存储目录 |
| `BACKUP_DIR` | `D:/Users/33284/Downloads/TXGJ-Backup` | 备份输出目录 |
| `MYSQLDUMP` | `D:/tools/mysql/bin/mysqldump.exe` | 备份工具路径 |

---

## 角色与权限

| 角色 | 可见范围 |
|---|---|
| 管理员（ADMIN） | 全部模块；用户/角色/配置/日志 |
| 录入员（CLERK） | 台账、审批、报表、日历；不含用户与配置 |
| 普通员工（EMPLOYEE） | 仅本人数据；补录、疑问、消息 |

权限按「模块 → 查看/新增/编辑/删除/导出」位存储于 `role_resources`，前端菜单与后端拦截共用同一份配置。

---

## 备份与恢复

- 每日 **13:00** 自动全量备份（数据库 + 附件），服务启动时若当日无备份会补一次。
- 产物按日期分目录：`TXGJ-Backup/2026-12-04/{sql, attachments_*.zip}`，保留 **30 天**。
- 手动触发：`POST /api/admin/backup/run`（管理员），或运行 `TXGJ-Backup/backup-db.bat`（应急）。

恢复：

```bash
mysql -uroot -p tiaoxiu_v4 < TXGJ-Backup/2026-12-04/tiaoxiu_v4_xxx.sql
# 附件解压回 ATTACH_DIR
```

---

## 测试

```bash
python tests/full-suite.py http://localhost:8620     # 39 项接口断言（三角色 × 全模块）
python tests/regression-pages.py                     # 44 条页面接口回归
python tests/ui-console-check.py <token> admin        # 管理员页面脚本异常检查
```

测试依赖三个账号：`admin`、`luruyuan`（录入员）、`test_emp`（员工）。

---

## 版本

- **v1.00** 初始版本：台账、审批、统计、权限基础能力
- **v1.01** 计算模式（自动/标准）、日历、消息、日志
- **v1.02** 加班时段收紧、余额全链路校验、来源字段、角色管理重做、附件票据、限流、滑动续期、每日备份、外键约束
- **v1.03** 多标签页（右键菜单 / 局部刷新 / F5 持久化）、统一 InfoTooltip、日期区间选择器、折线图与环形图重写、台账组合查询与多字段排序、规则参数真正生效（禁用时段/附件上限/口令长度）、统计仅含在职账号、个人中心左右分栏、顶部导航精简
- **v1.04** 员工选择器（姓名/全拼/首字母搜索）、全局控件尺寸规范与 12 列表单栅格、时间滚轮与 `24:00` 支持、规则参数保存/删除二次确认与未保存离开拦截、配置审计记录旧值与新值；安全加固（附件归属与票据绑定、XSS 实体绕过防护、统一安全响应头、分页上限、限流内存清理、`/api/health`）

本迭代的系统复盘与上线建议见 [`docs/复盘-2026-12-10.md`](docs/复盘-2026-12-10.md)。

详细需求、设计与测试报告见内部文档库（不在本仓库）。
