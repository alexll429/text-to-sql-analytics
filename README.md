# Text-to-SQL 数据分析平台

> Java 17 · Spring Boot 3.5.16 · Spring AI 1.1.8（M2 接入）· MySQL 8 · Maven
>
> 个人学习项目 / 求职项目。详细设计与 6 周计划见
> [项目计划书](../简历优化交付/Text-to-SQL数据分析平台-项目计划书.docx)。

## 当前进度

**M1（地基 + 固定 SQL）已完成并验证（2026-12-25）。**

- [x] Spring Boot 3.5.16 工程（Maven，Java 17）
- [x] Maven Wrapper（`mvnw` / `mvnw.cmd`），首次运行会自动下载 Maven 3.9.16
- [x] Spring Web / JDBC / Validation / Actuator / MySQL 驱动
- [x] 数据库结构 `db/init.sql`、可复现的合成数据 `db/seed.sql`
- [x] 只读账号创建示例 `db/create_readonly_user.sql.example`
- [x] 无数据库依赖的 `/api/ping` 接口
- [x] M1 固定 SQL 接口 `GET /api/demo/top-products`（使用只读账号查询）
- [x] 在本机 MySQL 中执行 `init.sql` / `seed.sql` 并创建 `analyst_ro`
- [x] 用真实数据库验证 `/api/demo/top-products`
- [ ] M2：接入 Spring AI、实现 `/api/ask`、SqlGuard、评测

> 当前版本没有把 AI 模型接入放进 pom；Spring AI 的 BOM 已准备好（1.1.8），
> 在 M2 再添加 `spring-ai-starter-model-deepseek`（或其他模型 starter）并配置 API Key。

本机 smoke test（2026-12-25）：

- `mvn package`（JDK 17）成功；
- `GET /api/ping` 返回 200：`{"status":"UP","service":"text-to-sql-analytics","version":"0.1.0-SNAPSHOT"}`；
- 数据库已初始化：20 个客户、20 个商品、100 条订单（80 PAID / 10 REFUNDED / 10 CANCELLED）、200 条订单明细；
- 只读账号 `analyst_ro` 查询成功；直接用该账号执行 UPDATE 被 MySQL 拒绝（ERROR 1142）；
- `GET /api/demo/top-products` 返回 200、rowCount=5：蓝牙音箱 2844.30、蓝牙耳机 1516.20、27英寸显示器 1169.10、智能手环 1136.20、双肩背包 995.00。
- 本机 PATH 默认是 Java 8；`scripts/run-local.ps1` 会自动优先使用已安装的 JDK 17。

## 环境

- JDK 17（本机 PATH 默认 Java 是 1.8，**IDEA 里 Project SDK 要选 17**）
- MySQL 8（本机 MySQL 8.0.37 服务 `MySQL80` 正在运行；版本号来自 2026-12-25 检查）
- Maven：不需要全局安装，项目自带 `mvnw.cmd`
- Docker：不是运行前提

## 快速开始（M1）

### 最省事的方式（推荐）

在项目根目录打开 PowerShell，依次执行：

```powershell
.\scripts\init-db.ps1     # 按提示输入 MySQL root 密码；脚本会初始化数据库、创建只读账号并写入 .env.local
.\scripts\run-local.ps1    # 加载 .env.local 并启动 Spring Boot
```

如果 PowerShell 报“禁止运行脚本”，改用下面这条命令（ExecutionPolicy Bypass 只对本次进程生效）：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\init-db.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\run-local.ps1
```

`init-db.ps1` 只需要你输入有管理员权限的 MySQL root 密码；它不会把 root 密码写入任何文件，
生成的 `analyst_ro` 随机密码只保存在被 Git 忽略的 `.env.local` 中。
启动后另开一个终端验证：

```powershell
curl.exe http://localhost:8080/api/ping
curl.exe http://localhost:8080/api/demo/top-products
```

下面是不使用脚本时的手工步骤，供你了解每一步在做什么。

### 1. 初始化演示数据库

在项目根目录打开 PowerShell，用你有权限的 MySQL 管理员账号执行（会提示输入密码）：

```powershell
mysql -u root -p --default-character-set=utf8mb4
```

进入 `mysql>` 后依次执行：

```sql
source db/init.sql;
source db/seed.sql;
```

然后创建应用用的**只读**账号。打开 `db/create_readonly_user.sql.example`，
把密码占位符替换成你自己的强密码，另存为 `db/create_readonly_user.sql`，
再在 `mysql>` 中执行：

```sql
source db/create_readonly_user.sql;
```

> 不想用命令行，也可以用 MySQL Workbench 导入 SQL；结果一样。
> `db/create_readonly_user.sql` 和真实密码**不要提交到 Git**（已在 .gitignore）。

也可以直接复制 `db/seed.sql` 里的数据：它由 `db/generate_seed.py` 生成，seed 固定，
包含 20 个客户、20 个商品、100 条订单（80 PAID / 10 REFUNDED / 10 CANCELLED）、
200 条订单明细，全部是合成数据。

### 2. 设置连接环境变量并启动

```powershell
$env:DB_USERNAME = "analyst_ro"
$env:DB_PASSWORD = "你在上一步设置的只读账号密码"
.\mvnw.cmd spring-boot:run
```

> 若用的是自己的 MySQL 3306 实例，默认 `application.yml` 已指向 `localhost:3306/analytics_demo`。
> 端口或库名不同时可设置 `DB_URL` 覆盖。

### 3. 验证接口

```powershell
curl.exe http://localhost:8080/api/ping
curl.exe http://localhost:8080/api/demo/top-products
```

`/api/ping` 不依赖数据库；`/api/demo/top-products` 使用只读账号执行一条**固定 SQL**：

```sql
SELECT p.id, p.name, SUM(oi.quantity * oi.unit_price) AS sales_amount
FROM orders o
JOIN order_items oi ON oi.order_id = o.id
JOIN products p ON p.id = oi.product_id
WHERE o.status = 'PAID'
  AND o.created_at >= '2025-10-01 00:00:00'
  AND o.created_at < '2025-11-01 00:00:00'
GROUP BY p.id, p.name
ORDER BY sales_amount DESC
LIMIT 5;
```

成功的响应会包含 `sql`、`rowCount` 和 `rows`。如果数据库尚未准备好，接口会返回
`503` 以及「数据库暂不可用」的提示；不会伪装成查询成功。

### 4. 运行测试

```powershell
.\mvnw.cmd test
```

M1 阶段还没有加入 Testcontainers 集成测试（本机未安装 Docker，且 M2 之前先保证最小链路）。
M2 开始会补充：

- 模型调用接口的 mock 测试；
- `SqlGuard` 的安全单元测试；
- M4 的评测集与回归脚本。

## 目录

```text
.
├─ pom.xml
├─ mvnw / mvnw.cmd
├─ src/main/java/com/xule/text2sql/
│  ├─ Text2SqlApplication.java
│  ├─ system/PingController.java
│  └─ demo/DemoQueryController.java
├─ src/main/resources/application.yml
├─ db/
│  ├─ init.sql
│  ├─ seed.sql
│  ├─ generate_seed.py
│  └─ create_readonly_user.sql.example
├─ scripts/
│  ├─ init-db.ps1
│  └─ run-local.ps1
├─ docs/architecture.png
└─ README.md
```

## 下一步（M2）

1. 用真实数据验证 M1 的 `GET /api/demo/top-products`；
2. 在 `pom.xml` 增加 `spring-ai-starter-model-deepseek`；
3. 实现：
   - `AskOrchestrator` + `POST /api/ask`
   - `SchemaService`：从 `information_schema` 读表结构
   - `PromptBuilder`：schema + 指标口径 + few-shot
   - `SqlGuard`：先只允许 SELECT/单语句/白名单表，解析失败直接拒绝
   - 只读执行、结果返回、错误码
4. 先让模型生成的 SQL **只展示不执行**，验证后再接入安全执行。

## 安全提醒

- 应用运行只使用 `analyst_ro` 只读账号，不使用 root。
- 不要把 API Key、数据库密码写进代码、README 或 Git 提交。
- 演示数据全部是合成数据，不含真实个人信息。
- 还没有 SqlGuard 之前，不要把模型生成的 SQL 直接执行。
