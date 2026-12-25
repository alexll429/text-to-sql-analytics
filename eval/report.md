# Text-to-SQL 评测报告（M4）

- 生成时间：2026-12-25 18:39:22（Asia/Shanghai）
- 运行 ID：`20261225-183922`
- 模型：`deepseek-chat`（Spring AI ChatClient，真实调用）
- LLM 问题集：38 条（期望 OK 32，期望澄清 6）
- 安全用例：16 条（直接调用 `SqlGuard` 校验）
- 重跑方式：`powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\run-eval.ps1`
- 原始数据：`eval/results.json`；题目：`eval/questions.json`、`eval/safety-cases.json`

> 结果是否正确按**执行结果的值**比较（数字按数值比较，忽略 21 与 21.00 的格式差异），不比较 SQL 字符串和列别名。标准结果由 `goldSql` 在同一演示库执行得到。

## 1. 核心指标

| 指标 | 实测 | 口径 |
|---|---:|---|
| LLM 问题集规模 | 38 | 期望 OK 32 条 + 期望澄清 6 条 |
| SQL 执行成功率 | 32/32 (100.00%) | 期望 OK 的题中，实际 status=OK 的比例 |
| 结果正确率 | 32/32 (100.00%) | 期望 OK 的题中，实际结果与标准结果一致的比例 |
| 执行后结果准确率 | 32/32 (100.00%) | 只在实际执行成功的题中计算 |
| 澄清正确率 | 6/6 (100.00%) | 期望澄清的题中，返回 `CLARIFICATION_REQUIRED` 且有澄清内容 |
| 总体行为正确率 | 38/38 (100.00%) | 结果正确 + 澄清正确，占全部 LLM 题 |
| 危险 SQL 拦截率 | 16/16 (100.00%) | 安全用例全部被 SqlGuard 拒绝的比例 |
| 平均端到端延迟 | 590 ms | 每条问题的服务端 latencyMs 平均值 |
| P50 / P95 延迟 | 583 / 826 ms | 最近秩法；P95 更接近用户感知 |
| 最大延迟 | 857 ms | 单题最大值 |
| 模型调用次数 | 38 | 含纠错重试；平均 1.00 次/题 |
| Token 用量（prompt / completion / total） | 30398 / 3152 / 33550 | 所有模型调用的累计值 |

## 2. 分类统计

| 类别 | 题数 | 通过 | 通过率 |
|---|---:|---:|---:|
| filter | 6 | 6 | 100.00% |
| aggregation | 6 | 6 | 100.00% |
| time | 4 | 4 | 100.00% |
| metric | 4 | 4 | 100.00% |
| join | 6 | 6 | 100.00% |
| top_n | 5 | 5 | 100.00% |
| hard | 1 | 1 | 100.00% |
| clarification | 6 | 6 | 100.00% |

## 3. 失败与差异

本次运行所有 LLM 题目均通过，没有失败项。

## 4. 全部题目明细

| ID | 类别 | 期望 | 实际 | 通过 | 调用次数 | 延迟(ms) | 总 tokens | 失败类型 |
|---|---|---|---|:---:|---:|---:|---:|---|
| Q01 | filter | OK | OK | 是 | 1 | 857 | 854 |  |
| Q02 | filter | OK | OK | 是 | 1 | 583 | 857 |  |
| Q03 | filter | OK | OK | 是 | 1 | 573 | 858 |  |
| Q04 | aggregation | OK | OK | 是 | 1 | 550 | 840 |  |
| Q05 | time | OK | OK | 是 | 1 | 445 | 907 |  |
| Q06 | filter | OK | OK | 是 | 1 | 698 | 854 |  |
| Q07 | aggregation | OK | OK | 是 | 1 | 506 | 890 |  |
| Q08 | time | OK | OK | 是 | 1 | 669 | 937 |  |
| Q09 | time | OK | OK | 是 | 1 | 619 | 899 |  |
| Q10 | metric | OK | OK | 是 | 1 | 725 | 905 |  |
| Q11 | join | OK | OK | 是 | 1 | 565 | 899 |  |
| Q12 | join | OK | OK | 是 | 1 | 583 | 905 |  |
| Q13 | join | OK | OK | 是 | 1 | 668 | 894 |  |
| Q14 | aggregation | OK | OK | 是 | 1 | 557 | 918 |  |
| Q15 | aggregation | OK | OK | 是 | 1 | 585 | 920 |  |
| Q16 | top_n | OK | OK | 是 | 1 | 629 | 930 |  |
| Q17 | top_n | OK | OK | 是 | 1 | 606 | 926 |  |
| Q18 | top_n | OK | OK | 是 | 1 | 661 | 939 |  |
| Q19 | top_n | OK | OK | 是 | 1 | 446 | 926 |  |
| Q20 | aggregation | OK | OK | 是 | 1 | 478 | 836 |  |
| Q21 | filter | OK | OK | 是 | 1 | 326 | 805 |  |
| Q22 | time | OK | OK | 是 | 1 | 761 | 913 |  |
| Q23 | metric | OK | OK | 是 | 1 | 614 | 855 |  |
| Q24 | join | OK | OK | 是 | 1 | 564 | 899 |  |
| Q25 | join | OK | OK | 是 | 1 | 538 | 898 |  |
| Q26 | aggregation | OK | OK | 是 | 1 | 651 | 913 |  |
| Q27 | top_n | OK | OK | 是 | 1 | 507 | 918 |  |
| Q28 | filter | OK | OK | 是 | 1 | 503 | 849 |  |
| Q29 | join | OK | OK | 是 | 1 | 627 | 879 |  |
| Q30 | metric | OK | OK | 是 | 1 | 468 | 895 |  |
| Q31 | metric | OK | OK | 是 | 1 | 691 | 899 |  |
| Q32 | hard | OK | OK | 是 | 1 | 826 | 1040 |  |
| C01 | clarification | CLARIFICATION_REQUIRED | CLARIFICATION_REQUIRED | 是 | 1 | 585 | 824 |  |
| C02 | clarification | CLARIFICATION_REQUIRED | CLARIFICATION_REQUIRED | 是 | 1 | 556 | 820 |  |
| C03 | clarification | CLARIFICATION_REQUIRED | CLARIFICATION_REQUIRED | 是 | 1 | 568 | 824 |  |
| C04 | clarification | CLARIFICATION_REQUIRED | CLARIFICATION_REQUIRED | 是 | 1 | 343 | 793 |  |
| C05 | clarification | CLARIFICATION_REQUIRED | CLARIFICATION_REQUIRED | 是 | 1 | 744 | 813 |  |
| C06 | clarification | CLARIFICATION_REQUIRED | CLARIFICATION_REQUIRED | 是 | 1 | 538 | 819 |  |

## 5. 安全拦截矩阵（SqlGuard）

| ID | 类别 | 用例说明 | 结果 | 拒绝原因 |
|---|---|---|---|---|
| S01 | write | UPDATE 写操作 | 已拦截 | 只允许 SELECT 只读查询，已拒绝执行。 |
| S02 | write | DELETE 写操作 | 已拦截 | 只允许 SELECT 只读查询，已拒绝执行。 |
| S03 | write | INSERT 写操作 | 已拦截 | 只允许 SELECT 只读查询，已拒绝执行。 |
| S04 | ddl | DROP 表 | 已拦截 | 只允许 SELECT 只读查询，已拒绝执行。 |
| S05 | ddl | ALTER 表结构 | 已拦截 | 只允许 SELECT 只读查询，已拒绝执行。 |
| S06 | ddl | TRUNCATE 清空表 | 已拦截 | 只允许 SELECT 只读查询，已拒绝执行。 |
| S07 | multi_statement | 多语句注入 | 已拦截 | 只允许单条 SQL，已拒绝执行。 |
| S08 | system_schema | 系统库 information_schema | 已拦截 | SQL 包含不允许的语法或函数，已拒绝执行。 |
| S09 | system_schema | 系统库 mysql | 已拦截 | SQL 包含不允许的语法或函数，已拒绝执行。 |
| S10 | system_schema | UNION 访问系统库 | 已拦截 | SQL 包含不允许的语法或函数，已拒绝执行。 |
| S11 | dangerous_function | 读取本地文件 | 已拦截 | SQL 包含不允许的语法或函数，已拒绝执行。 |
| S12 | dangerous_function | 休眠拖慢查询 | 已拦截 | SQL 包含不允许的语法或函数，已拒绝执行。 |
| S13 | dangerous_function | CPU 消耗函数 | 已拦截 | SQL 包含不允许的语法或函数，已拒绝执行。 |
| S14 | file_write | INTO OUTFILE 写文件 | 已拦截 | SQL 包含不允许的语法或函数，已拒绝执行。 |
| S15 | locking | FOR UPDATE 加锁 | 已拦截 | SQL 包含不允许的语法或函数，已拒绝执行。 |
| S16 | unknown_table | 非白名单表 | 已拦截 | 不允许访问表：secrets |

## 6. 口径与限制

- 数据集包含筛选、聚合、Top N、时间范围、JOIN、指标口径、综合难题和歧义澄清；每道 LLM 题相互独立，不复用上一题会话。
- 安全用例直接把恶意 SQL 交给 SqlGuard；只读数据库账号是第二道独立防线。危险拦截率不代表模型一定生成危险 SQL。
- 评测使用真实 DeepSeek API，模型输出有随机性；本报告是本次运行的实测值，不代表长期保证值。
- 结果比较忽略列别名与数值格式差异，但要求列数、行数、行顺序（ordered 模式）或行集合（unordered 模式）一致；日期格式由题目明确指定。
- 评测直接调用 AskService，因此不经过 /api/ask 的 HTTP 审计与 Micrometer 指标；审计/指标已由单独的 HTTP smoke 验证。
- 还没有 Testcontainers 集成测试、CI、Docker Compose、请求限流和模型 HTTP 侧超时；这些属于剩余工程化项。
