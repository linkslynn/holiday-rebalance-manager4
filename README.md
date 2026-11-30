# 调休管家 4.0

加班转调休一体化管理系统。前后端分离，内网单实例部署。

## 目录

```
backend/     Spring Boot 3.3.5 + MySQL，端口 8620
frontend/    Vue 3 + Vite，开发端口 8621（/api 代理到 8620）
sql/         建表、迁移、初始化脚本（按 01→02→03 顺序执行）
scripts/     启动 / 停止脚本
```

文档（需求、设计、QA、迭代记录）不放在本目录，见 `D:\调休管家-文档\00-索引.md`。
数据库备份与交付包在 `D:\调休管家-存档\`。

## 本地运行

后端：

```bash
cd backend
mvn spring-boot:run          # 或在 IDEA 里运行 Tiaoxiu4Application
```

前端：

```bash
cd frontend
npm install
npm run dev                  # http://localhost:8621
```

浏览器请用 `localhost`，不要用 `127.0.0.1`（Vite 在 Windows 上只监听 localhost 的 IPv6 解析）。

## 环境

| 项 | 值 |
|----|----|
| JDK | 17 |
| Maven | 3.9+ |
| Node | 22 |
| MySQL | 8.x，库名 `tiaoxiu_v4` |
| 后端端口 | 8620 |
| 前端端口 | 8621 |

数据库连接在 `backend/src/main/resources/application.yml`，默认 `root/root`，可用环境变量
`DB_USERNAME` / `DB_PASSWORD` / `DB_NAME` / `JWT_SECRET` 覆盖。

首次部署按顺序执行 `sql/01_schema.sql`、`sql/02_migrate_from_v2.sql`、`sql/03_seed.sql`。
注意 `01_schema.sql` 内含 `DROP DATABASE`，只在初始化时使用。

## 账号

管理员由环境变量 `ADMIN_DEFAULT_PASSWORD` 或库内初始数据决定；测试库内置 `admin`。
普通员工账号由管理员在「用户管理」中创建，初始密码首次登录需强制修改。
