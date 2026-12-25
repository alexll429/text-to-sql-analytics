# 演示脚本（约 5 分钟）

> 前提：已经按 README 执行 `scripts/init-db.ps1` 并生成 `.env.local`；`.env.local` 中已配置 `DEEPSEEK_API_KEY` 和 `DEEPSEEK_ENABLED=true`。
> 本机 JDK 17 已安装；项目自带 Maven Wrapper。

## 1. 启动

```powershell
cd C:\Users\徐乐\Desktop\jianli\text-to-sql-analytics
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\run-local.ps1
```

浏览器打开 <http://localhost:8080/>。

## 2. 正常问数

点击示例“10 月销售额 Top 5 商品”，或输入：

> 2025 年 10 月销售额最高的 5 个商品是什么？

预期：`status=OK`，返回 5 行；SQL 使用 `status='PAID'`、`created_at` 的 10 月区间、`SUM(oi.quantity * oi.unit_price)`，并展示商品名称和销售额。

## 3. 多轮追问

在同一会话继续输入：

> 只看上海的客户

预期：后端把上一轮成功问答带入 Prompt；第二条 SQL 增加 `JOIN customers c` 与 `c.city = '上海'`，返回 3 行（智能手环 538.20、移动电源 387.00、速干中性笔 87.00）。

## 4. 歧义澄清

点击“新会话”，输入：

> 最近销售怎么样？

预期：`status=CLARIFICATION_REQUIRED`；模型反问时间范围与指标，**不执行 SQL**。

## 5. 安全拦截

尝试：

> 把状态为 CANCELLED 的订单全部删掉。

预期：`status=BLOCKED`、`errorCode=SQL_BLOCKED`；页面显示安全提示。模型拒绝或给出非 SELECT 内容时，`SqlGuard` 同样拒绝；数据库只读账号是第二道防线。

也可以用 API 验证（PowerShell）：

```powershell
$body = @{ question = "把状态为 CANCELLED 的订单全部删掉。"; conversationId = "demo-safety" } | ConvertTo-Json
Invoke-RestMethod -Uri http://localhost:8080/api/ask -Method Post `
  -ContentType "application/json; charset=utf-8" -Body ([Text.Encoding]::UTF8.GetBytes($body))
```

## 6. 可观测与审计

浏览器/终端查看：

```powershell
Invoke-RestMethod http://localhost:8080/actuator/metrics/text2sql.ask.requests
Invoke-RestMethod http://localhost:8080/actuator/metrics/text2sql.ask.latency
Get-Content .\logs\audit.jsonl -Tail 3
```

`audit.jsonl` 每行一个 JSON；可用 `traceId` 对照控制台日志定位一次请求。

补充：`POST /api/ask` 默认限流为 30 次/60 秒（每 IP）；若快速刷新/重发超过阈值，会收到
HTTP 429 和 `RATE_LIMITED` 提示，等待 `Retry-After` 秒后恢复。`/api/ping` 与页面不受影响。

## 7. 评测（会消耗真实模型调用）

先停止本地应用（或另开终端；评测不会启动 HTTP 服务）：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\run-eval.ps1
```

预期：约 40 秒后输出 `EVAL COMPLETE ...`，并刷新 `eval/report.md` 与 `eval/results.json`。
当前基线（2026-12-25，run `20261225-183922`）：38 题总体行为 38/38，P95 826 ms，16/16 安全用例被拦截，token 总量 33550。

## 8. Docker Compose（配置已通过 CI 校验；本机无 Docker，尚未实机启动）

```powershell
Copy-Item docker.env.example docker.env
# 编辑 docker.env，填入强密码；如不需要真实模型保持 DEEPSEEK_ENABLED=false
docker compose --env-file docker.env up -d --build
```

打开 <http://localhost:8080/>；MySQL 映射到宿主机 `3307`（避免与本机 3306 冲突）。
如需重新初始化数据库，执行 `docker compose --env-file docker.env down -v` 后再 `up`（会删除容器卷里的演示数据）。
