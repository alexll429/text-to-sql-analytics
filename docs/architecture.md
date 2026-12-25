# 架构说明

## 1. 总览

本项目是一个**模块化单体**的 Text-to-SQL 数据分析应用：Java 17 + Spring Boot 3.5 + Spring AI 1.1 + MySQL 8。
模型只负责把自然语言问题转成候选 SQL；SQL 的安全校验、只读执行和事实数据都由应用与数据库负责。

```mermaid
flowchart LR
    UI["Web UI<br/>GET /"] --> API["AskController<br/>POST /api/ask"]
    API --> ORCH["AskService<br/>编排 / 重试 / 澄清"]
    ORCH --> SCHEMA["SchemaService<br/>information_schema"]
    ORCH --> PROMPT["PromptBuilder<br/>system + metrics + few-shot"]
    ORCH --> LLM["SqlGenerator<br/>Spring AI DeepSeek 或 mock"]
    LLM --> EXTRACT["SqlExtractor"]
    EXTRACT --> GUARD["SqlGuard<br/>JSqlParser AST + 白名单"]
    GUARD --> QUERY["QueryService<br/>JdbcTemplate / 5s 超时 / 200 行"]
    QUERY --> DB[("MySQL 8<br/>analytics_demo<br/>只读账号 analyst_ro")]
    SCHEMA --> DB
    ORCH --> MEM["ConversationStore<br/>内存最近 5 轮"]
    API --> METRICS["AskMetrics<br/>Micrometer"]
    API --> AUDIT["AuditService<br/>logs/audit.jsonl"]
    EVAL["EvalRunner<br/>profile=eval"] --> ORCH
    EVAL --> DB
```

可查看 [架构图](architecture.png)。详细设计与 6 周计划在仓库外的本地文档中（不属于本仓库）。

## 2. 模块边界

| 模块 | 关键类 | 职责 |
|---|---|---|
| 接入 | `AskController`、`PingController`、`DemoQueryController` | REST API、健康检查、固定 SQL 演示 |
| 编排 | `AskService` | 组装 Schema/提示词、调用模型、提取 SQL、过 Guard、执行、重试、写入会话 |
| 上下文 | `SchemaService`、`PromptBuilder` | 读取白名单表结构；加载 system / metrics / few-shot |
| 生成 | `SqlGenerator`、`SpringAiSqlGenerator`、`MockSqlGenerator` | Spring AI ChatClient 适配；无 Key 时的本地测试桩 |
| 安全 | `SqlGuard`、`SqlExtractor`、`GuardResult` | Markdown 提取；AST 解析、SELECT-only、单语句、表白名单、系统库/危险语法拦截、外层 LIMIT |
| 执行 | `QueryService`、`QueryResult` | 只读账号查询；5 秒超时；最多 200 行；标记截断 |
| 会话 | `ConversationStore`、`ConversationTurn` | 按 conversationId 保存最近 5 轮成功问答；仅内存 |
| 观测 | `AskMetrics`、`AuditService` | Micrometer 指标；JSONL 审计（不记录 Key / prompt） |
| 评测 | `EvalRunner`、`ResultComparator` | 真实模型离线评测；按结果值比较；生成 Markdown/JSON 报告 |
| 配置 | `Text2SqlProperties` | 白名单表、schema、maxRows、queryTimeout、maxSqlLength |

## 3. 一次 `/api/ask` 的流程

1. `AskController` 校验请求（`question` 非空且 ≤ 500 字符）；读取/生成 `conversationId`。
2. `AskService` 生成 `traceId` 并写入 MDC；读取最近会话历史。
3. `SchemaService` 从 `information_schema.columns` 读取 4 张白名单表的真实字段。
4. `PromptBuilder` 组合 system prompt、schema、指标口径、few-shot、历史的问题与 SQL。
5. `SqlGenerator` 调用 DeepSeek（或 mock），返回文本与 token 用量。
6. `SqlExtractor` 去掉 Markdown 代码围栏；`AskService` 识别 `CLARIFY:` 澄清回复。
7. `SqlGuard` 用 JSqlParser 解析为 AST：
   - 仅单条语句；
   - 仅 `Select`；
   - 表必须在 `customers / products / orders / order_items` 白名单；
   - 禁止系统库、`SLEEP/BENCHMARK/LOAD_FILE`、`INTO OUTFILE`、`FOR UPDATE` 等；
   - 外层加 `SELECT * FROM (...) AS _text2sql_guard LIMIT maxRows+1`。
8. `QueryService` 在只读账号连接上执行；读取最多 201 行，超 200 行则截断并标记。
9. 执行失败时，把安全错误信息（截断到 500 字符）发回模型纠正，最多 2 次；**每次重新过 SqlGuard**；超时不重试。
10. 成功后写入会话历史；`AskController` 记录指标并追加审计；返回 SQL、列、行、耗时、token、状态。

## 4. 安全模型

模型输出被视为不可信输入，采取多层防护：

| 层 | 措施 |
|---|---|
| Prompt 约束 | 系统提示要求只生成 SELECT、只使用白名单表、遵守指标口径 |
| SQL 结构校验 | JSqlParser AST：单语句、仅 SELECT、表/库白名单、危险语法黑名单 |
| 结果规模 | 外层 LIMIT 201 + JDBC 最大行数 + 最多返回 200 行；截断标记 |
| 执行隔离 | 应用只使用 `analyst_ro`（仅 SELECT）；root 仅用于一次性初始化 |
| 超时 | JDBC query timeout 5 秒（不重试）；Spring AI RestClient 连接 5 秒 / 读取 30 秒（`LLM_HTTP_*` 可配置），关闭其默认 10 次内部重试 |
| 限流 | `POST /api/ask` 每 IP 60 秒滑动窗口，默认 30 次；超限 429 + `Retry-After` |
| 数据范围 | 只连接演示库 `analytics_demo`；数据为合成数据 |
| 密钥 | Key/密码只放在未提交的 `.env.local` 或环境变量；日志/审计不记录 |

已知边界：规则/正则不构成形式化证明；`SqlGuard` 的未知语法一律拒绝。当前限流是单进程内存实现；模型 HTTP 超时已配置，但没有 token 预算/费用上限。真实线上系统还应增加网络隔离、账户轮换、分布式限流、审计落库和更细的权限。

## 5. 评测与可观测

- `EvalRunner` 使用 `eval` profile（`spring.main.web-application-type=none`），以真实模型逐题调用 `AskService`。
- 安全评测用例直接送 `SqlGuard`，验证 16 条危险 SQL 全部被拒。
- 评测输出 `eval/report.md` 与 `eval/results.json`；见 [评测报告](../eval/report.md)。
- 运行期指标：`text2sql.ask.requests`、`.errors`、`.latency`、`.attempts`、`.tokens`、`.truncated`。
- 审计：`logs/audit.jsonl`，每行一个 JSON；用 `traceId` 与服务日志对应。

## 6. 部署形态

- 本地开发：Windows + JDK 17 + MySQL 80（本机 3306）+ `scripts/run-local.ps1`。
- 容器演示：`compose.yaml` 启动 MySQL 8.0.37 + 应用；MySQL 首次初始化执行 `db/init.sql`、`db/seed.sql` 和只读账号脚本。
- CI：`.github/workflows/ci.yml` 在 ubuntu-latest 运行 `./mvnw test`（含 Docker 上的 Testcontainers 集成测试）、打包和 compose 配置校验。

> GitHub Actions CI 已通过（含 Testcontainers 集成测试与 compose 配置校验，run 51797745735）。原开发机没有 Docker，因此 `docker compose up` 尚未实机启动；详见 README 的“验证状态”。
