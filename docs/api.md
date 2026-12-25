# API 说明

默认地址：`http://localhost:8080`。所有 JSON 都是 UTF-8。

## GET /

简单 Web UI（静态页）。支持示例问题、SQL/结果展示、澄清/拦截/错误提示和多轮 `conversationId`。

## GET /api/ping

不访问数据库的健康检查。

```json
{"status":"UP","service":"text-to-sql-analytics","version":"0.1.0-SNAPSHOT"}
```

## GET /api/demo/top-products

M1 的固定 SQL：2025 年 10 月有效订单销售额 Top 5 商品。使用只读账号查询。
数据库未准备好时返回 HTTP 503 与中文提示；成功时返回 `sql`、`rowCount`、`rows`。

## POST /api/ask

请求体：

```json
{
  "question": "2025 年 10 月销售额最高的 5 个商品是什么？",
  "conversationId": "可选，同一会话追问时复用"
}
```

- `question`：必填，1–500 字符。
- `conversationId`：可选，≤ 64 字符；不传时服务端生成并返回。同一会话共用最近 5 轮**成功**问答。
- 成功响应示例（节选）：

```json
{
  "traceId": "a08ecdf6cb61",
  "conversationId": "web-2f...",
  "status": "OK",
  "question": "2025 年 10 月销售额最高的 5 个商品是什么？",
  "sql": "SELECT p.name AS product_name, ... LIMIT 5",
  "columns": ["product_name", "sales_amount"],
  "rows": [{"product_name": "蓝牙音箱", "sales_amount": 2844.30}],
  "rowCount": 5,
  "truncated": false,
  "explanation": "已执行只读查询，返回 5 行。...",
  "attempts": 1,
  "promptTokens": 794,
  "completionTokens": 122,
  "totalTokens": 916,
  "latencyMs": 1338
}
```

响应字段：

| 字段 | 说明 |
|---|---|
| `traceId` | 请求追踪 ID；服务日志与 `logs/audit.jsonl` 中可用它定位 |
| `conversationId` | 会话 ID；不传时由服务端生成 |
| `status` | `OK` / `CLARIFICATION_REQUIRED` / `BLOCKED` / `ERROR` |
| `sql` | 成功时为校验后展示的 SQL；`BLOCKED` 时为候选内容 |
| `columns` / `rows` / `rowCount` / `truncated` | 仅成功时返回；最多 200 行 |
| `explanation` | 结果说明（模板，不二次调用模型） |
| `errorCode` / `message` | 失败、被拦截或需要澄清时的明确原因 |
| `attempts` / `promptTokens` / `completionTokens` / `totalTokens` | 本次请求累计的模型调用次数与 token 用量 |
| `latencyMs` | 服务端处理耗时 |

### 状态与错误码

| status | 典型 errorCode | 含义 |
|---|---|---|
| OK | — | SQL 通过 SqlGuard，已在只读账号执行并返回结果 |
| CLARIFICATION_REQUIRED | `CLARIFICATION_REQUIRED` | 问题缺少时间/指标/对象，模型先反问；`message` 为澄清内容 |
| BLOCKED | `SQL_BLOCKED` | SQL 未通过结构校验（写操作、多语句、系统库、危险函数、非白名单表等） |
| ERROR | `LLM_UNAVAILABLE` | 未启用模型（缺少 `DEEPSEEK_API_KEY` / `DEEPSEEK_ENABLED=true`） |
| ERROR | `LLM_FAILED` | 模型调用失败、超时或返回空内容（默认模型连接 5 秒 / 读取 30 秒；超时不会重试 10 次） |
| ERROR | `LLM_INVALID_OUTPUT` | 模型返回内容为空，无法提取 SQL |
| ERROR | `QUERY_FAILED` | SQL 执行失败，且已重试 2 次仍失败 |
| ERROR | `QUERY_TIMEOUT` | 查询超过 5 秒（不重试） |
| ERROR | `INTERNAL_ERROR` | 未预期错误（不会返回堆栈或密钥） |

HTTP 状态说明：`/api/ask` 的业务结果（包括 BLOCKED/ERROR/澄清）以 HTTP 200 + `status` 返回；
请求体校验失败（空问题、超长等）由 Spring Validation 返回 HTTP 400。

模型侧超时：默认连接 5 秒、读取 30 秒，可用 `LLM_HTTP_CONNECT_TIMEOUT_MS` / `LLM_HTTP_READ_TIMEOUT_MS` 调整。
Spring AI 的内部重试已设为 1 次，因此一次模型超时不会在后台反复重试十几分钟；最终返回 `status=ERROR`、`errorCode=LLM_FAILED`。

### 限流

`POST /api/ask` 默认按客户端 IP 做 60 秒滑动窗口限流，最多 30 次；可用环境变量
`RATE_LIMIT_MAX_REQUESTS`、`RATE_LIMIT_WINDOW_SECONDS`（或同名 Spring 配置）调整。
超限时返回 HTTP 429、`Retry-After: <秒>`，响应体：

```json
{"timestamp":"2026-12-25T12:28:31.730Z","status":"ERROR","errorCode":"RATE_LIMITED","message":"请求过于频繁，请稍后再试。","latencyMs":0}
```

`GET /api/ping` 和静态页面不受限流影响。当前限流是单进程内存实现，重启会清空，生产环境应换成集中式限流。

## 评测命令（非 HTTP）

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\run-eval.ps1
```

使用 `eval` profile 执行 `EvalRunner`，输出 `eval/report.md`、`eval/results.json`。详见 [评测报告](../eval/report.md)。

## Actuator

`GET /actuator/health`、`GET /actuator/metrics`、`GET /actuator/info` 暴露；未暴露 env/beans/heapdump 等敏感端点。

自定义指标：

```text
text2sql.ask.requests?tag=status:OK
text2sql.ask.errors?tag=errorCode:SQL_BLOCKED
text2sql.ask.latency
text2sql.ask.attempts
text2sql.ask.tokens?tag=kind:total
text2sql.ask.truncated
```

## 审计

`logs/audit.jsonl`：每次 `/api/ask` 响应追加一行 JSON，包含 traceId、状态、SQL、行数、错误码、attempts、token 与 latencyMs。**不包含 API Key、数据库密码或完整 prompt**。路径可用环境变量 `AUDIT_FILE` 覆盖。
