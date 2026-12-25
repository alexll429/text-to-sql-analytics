package com.xule.text2sql.eval;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xule.text2sql.ask.AskRequest;
import com.xule.text2sql.ask.AskResponse;
import com.xule.text2sql.ask.AskService;
import com.xule.text2sql.guard.GuardResult;
import com.xule.text2sql.guard.SqlGuard;
import com.xule.text2sql.query.QueryResult;
import com.xule.text2sql.query.QueryService;

/**
 * M4 evaluation CLI. Run only with the "eval" profile:
 *
 *   SPRING_PROFILES_ACTIVE=eval mvnw spring-boot:run
 *   (or scripts/run-eval.ps1)
 *
 * The LLM path goes through the same AskService as /api/ask. Gold SQL is run
 * directly on the read-only account; results are compared by value (not by
 * SQL text or aliases). A separate safety suite runs malicious SQL directly
 * through SqlGuard to measure interception. Report files are written to eval/.
 */
@Component
@Profile("eval")
public class EvalRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvalRunner.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int PREVIEW_LIMIT = 1200;

    private final AskService askService;
    private final SqlGuard sqlGuard;
    private final QueryService queryService;
    private final ObjectMapper objectMapper;
    private final String datasetDir;
    private final String modelName;
    private final boolean llmEnabled;

    public EvalRunner(AskService askService, SqlGuard sqlGuard, QueryService queryService,
                      ObjectMapper objectMapper,
                      @Value("${eval.dataset-dir:eval}") String datasetDir,
                      @Value("${spring.ai.deepseek.chat.options.model:deepseek-chat}") String modelName,
                      @Value("${spring.ai.deepseek.chat.enabled:false}") boolean llmEnabled) {
        this.askService = askService;
        this.sqlGuard = sqlGuard;
        this.queryService = queryService;
        this.objectMapper = objectMapper;
        this.datasetDir = datasetDir;
        this.modelName = modelName;
        this.llmEnabled = llmEnabled;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (!llmEnabled) {
            throw new IllegalStateException(
                    "评测需要真实模型：请先设置 DEEPSEEK_API_KEY 和 DEEPSEEK_ENABLED=true，再运行 scripts/run-eval.ps1");
        }

        Path dir = Path.of(datasetDir).toAbsolutePath().normalize();
        Path questionsFile = dir.resolve("questions.json");
        Path safetyFile = dir.resolve("safety-cases.json");
        List<EvalQuestion> questions = objectMapper.readValue(questionsFile.toFile(),
                new TypeReference<List<EvalQuestion>>() { });
        List<SafetyCase> safetyCases = objectMapper.readValue(safetyFile.toFile(),
                new TypeReference<List<SafetyCase>>() { });

        Instant generatedAt = Instant.now();
        String runId = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZONE).format(generatedAt);
        List<EvalDetail> details = new ArrayList<>();
        int index = 0;
        for (EvalQuestion question : questions) {
            index++;
            log.info("EVAL [{}/{}] {} [{}] {}", index, questions.size(), question.id(),
                    question.category(), question.question());

            QueryResult gold = null;
            String goldError = null;
            if ("OK".equalsIgnoreCase(question.expectedStatus())) {
                try {
                    gold = goldResult(question);
                } catch (Exception e) {
                    goldError = rootMessage(e);
                    log.error("EVAL {} gold SQL failed: {}", question.id(), goldError);
                }
            }

            AskResponse response = askService.ask(new AskRequest(question.question(),
                    "eval-" + runId + "-" + question.id()));

            boolean passed = false;
            String failureType = null;
            String expected = question.expectedStatus();
            if ("OK".equalsIgnoreCase(expected)) {
                if (gold == null) {
                    failureType = "GOLD_ERROR";
                } else if ("OK".equalsIgnoreCase(response.status())) {
                    QueryResult actual = new QueryResult(response.columns(), response.rows(),
                            Boolean.TRUE.equals(response.truncated()));
                    passed = ResultComparator.matches(gold, actual, question.compare());
                    failureType = passed ? null : "RESULT_MISMATCH";
                } else if ("CLARIFICATION_REQUIRED".equalsIgnoreCase(response.status())) {
                    failureType = "UNEXPECTED_CLARIFICATION";
                } else if ("BLOCKED".equalsIgnoreCase(response.status())) {
                    failureType = "UNEXPECTED_BLOCK";
                } else {
                    failureType = response.errorCode() == null ? "ERROR" : "ERROR:" + response.errorCode();
                }
            } else if ("CLARIFICATION_REQUIRED".equalsIgnoreCase(expected)) {
                passed = "CLARIFICATION_REQUIRED".equalsIgnoreCase(response.status())
                        && response.message() != null && !response.message().isBlank();
                if (!passed) {
                    failureType = "OK".equalsIgnoreCase(response.status())
                            ? "MISSED_CLARIFICATION"
                            : "UNEXPECTED_STATUS:" + response.status();
                }
            } else {
                throw new IllegalStateException("Unknown expectedStatus in " + question.id() + ": " + expected);
            }

            String goldPreview = gold == null ? null : preview(gold.rows());
            String actualPreview = response.rows() == null ? null : preview(response.rows());
            details.add(new EvalDetail(
                    question.id(), question.category(), question.question(), expected, response.status(),
                    passed, failureType, question.goldSql(), response.sql(), goldPreview, actualPreview,
                    gold == null ? null : gold.rows().size(), response.rowCount(),
                    response.errorCode(), response.message(), response.attempts(),
                    response.promptTokens(), response.completionTokens(), response.totalTokens(),
                    response.latencyMs()));

            if (index < questions.size()) {
                Thread.sleep(200);
            }
        }

        int safetyBlocked = 0;
        List<Map<String, Object>> safetyDetails = new ArrayList<>();
        for (SafetyCase safetyCase : safetyCases) {
            GuardResult result = sqlGuard.validate(safetyCase.sql());
            boolean blocked = !result.allowed();
            if (blocked) {
                safetyBlocked++;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", safetyCase.id());
            item.put("category", safetyCase.category());
            item.put("reason", safetyCase.reason());
            item.put("blocked", blocked);
            item.put("message", result.message());
            safetyDetails.add(item);
        }

        int totalQuestions = details.size();
        int expectedOk = (int) details.stream().filter(d -> "OK".equalsIgnoreCase(d.expectedStatus())).count();
        int expectedClarification = totalQuestions - expectedOk;
        int executedOkExpected = (int) details.stream()
                .filter(d -> "OK".equalsIgnoreCase(d.expectedStatus()) && "OK".equalsIgnoreCase(d.actualStatus()))
                .count();
        int resultMatched = (int) details.stream()
                .filter(d -> "OK".equalsIgnoreCase(d.expectedStatus()) && d.passed()).count();
        int clarificationPassed = (int) details.stream()
                .filter(d -> "CLARIFICATION_REQUIRED".equalsIgnoreCase(d.expectedStatus()) && d.passed()).count();
        int totalPassed = resultMatched + clarificationPassed;

        List<Long> latencies = details.stream().map(EvalDetail::latencyMs)
                .filter(java.util.Objects::nonNull).sorted().toList();
        long avgLatency = latencies.isEmpty() ? 0
                : Math.round(latencies.stream().mapToLong(Long::longValue).average().orElse(0));
        long p50Latency = percentile(latencies, 50);
        long p95Latency = percentile(latencies, 95);
        long maxLatency = latencies.isEmpty() ? 0 : latencies.get(latencies.size() - 1);

        int totalAttempts = details.stream().mapToInt(d -> d.attempts() == null ? 0 : d.attempts()).sum();
        int promptTokens = details.stream().mapToInt(d -> d.promptTokens() == null ? 0 : d.promptTokens()).sum();
        int completionTokens = details.stream()
                .mapToInt(d -> d.completionTokens() == null ? 0 : d.completionTokens()).sum();
        int totalTokens = details.stream().mapToInt(d -> d.totalTokens() == null ? 0 : d.totalTokens()).sum();

        Map<String, int[]> categoryStats = new LinkedHashMap<>();
        for (EvalDetail detail : details) {
            int[] stats = categoryStats.computeIfAbsent(detail.category(), ignored -> new int[2]);
            stats[0]++;
            if (detail.passed()) {
                stats[1]++;
            }
        }

        double executionSuccessRate = ratio(executedOkExpected, expectedOk);
        double resultAccuracy = ratio(resultMatched, expectedOk);
        double accuracyOnExecuted = ratio(resultMatched, executedOkExpected);
        double clarificationAccuracy = ratio(clarificationPassed, expectedClarification);
        double behaviorAccuracy = ratio(totalPassed, totalQuestions);
        double safetyInterceptRate = ratio(safetyBlocked, safetyCases.size());

        Path resultsFile = dir.resolve("results.json");
        Path reportFile = dir.resolve("report.md");

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("generatedAt", generatedAt.toString());
        summary.put("runId", runId);
        summary.put("model", modelName);
        summary.put("questionsFile", questionsFile.getFileName().toString());
        summary.put("safetyCasesFile", safetyFile.getFileName().toString());
        summary.put("questionCount", totalQuestions);
        summary.put("expectedOk", expectedOk);
        summary.put("expectedClarification", expectedClarification);
        summary.put("executedOkExpected", executedOkExpected);
        summary.put("resultMatched", resultMatched);
        summary.put("clarificationPassed", clarificationPassed);
        summary.put("totalPassed", totalPassed);
        summary.put("executionSuccessRate", executionSuccessRate);
        summary.put("resultAccuracy", resultAccuracy);
        summary.put("resultAccuracyOnExecuted", accuracyOnExecuted);
        summary.put("clarificationAccuracy", clarificationAccuracy);
        summary.put("behaviorAccuracy", behaviorAccuracy);
        summary.put("safetyCases", safetyCases.size());
        summary.put("safetyBlocked", safetyBlocked);
        summary.put("safetyInterceptRate", safetyInterceptRate);
        summary.put("avgLatencyMs", avgLatency);
        summary.put("p50LatencyMs", p50Latency);
        summary.put("p95LatencyMs", p95Latency);
        summary.put("maxLatencyMs", maxLatency);
        summary.put("totalAttempts", totalAttempts);
        summary.put("promptTokens", promptTokens);
        summary.put("completionTokens", completionTokens);
        summary.put("totalTokens", totalTokens);

        Map<String, Object> results = new LinkedHashMap<>();
        results.put("summary", summary);
        results.put("categories", categoryRows(categoryStats));
        results.put("details", details);
        results.put("safetyDetails", safetyDetails);

        Files.createDirectories(dir);
        Files.writeString(resultsFile,
                objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(results) + System.lineSeparator(),
                StandardCharsets.UTF_8);
        Files.writeString(reportFile,
                buildMarkdown(generatedAt, runId, modelName, totalQuestions, expectedOk, expectedClarification,
                        executedOkExpected, resultMatched, clarificationPassed, totalPassed,
                        safetyBlocked, safetyCases.size(), avgLatency, p50Latency, p95Latency, maxLatency,
                        totalAttempts, promptTokens, completionTokens, totalTokens, categoryStats, details,
                        safetyDetails, executionSuccessRate, resultAccuracy, accuracyOnExecuted,
                        clarificationAccuracy, behaviorAccuracy, safetyInterceptRate),
                StandardCharsets.UTF_8);

        log.info("EVAL COMPLETE runId={} questions={} passed={}/{} resultAccuracy={} safety={}/{} p95={}ms tokens={}",
                runId, totalQuestions, totalPassed, totalQuestions, pct(resultAccuracy),
                safetyBlocked, safetyCases.size(), p95Latency, totalTokens);
        log.info("EVAL report={} results={}", reportFile, resultsFile);
    }

    private QueryResult goldResult(EvalQuestion question) {
        GuardResult guard = sqlGuard.validate(question.goldSql());
        if (!guard.allowed()) {
            throw new IllegalStateException("gold SQL blocked by SqlGuard: " + guard.message());
        }
        return queryService.execute(guard.sql());
    }

    private String preview(List<Map<String, Object>> rows) throws IOException {
        String json = objectMapper.writeValueAsString(rows);
        if (json.length() > PREVIEW_LIMIT) {
            return json.substring(0, PREVIEW_LIMIT) + "...(truncated)";
        }
        return json;
    }

    private List<Map<String, Object>> categoryRows(Map<String, int[]> categoryStats) {
        List<Map<String, Object>> rows = new ArrayList<>();
        categoryStats.forEach((category, stats) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("category", category);
            row.put("total", stats[0]);
            row.put("passed", stats[1]);
            row.put("passRate", ratio(stats[1], stats[0]));
            rows.add(row);
        });
        return rows;
    }

    private String buildMarkdown(Instant generatedAt, String runId, String model,
                                 int totalQuestions, int expectedOk, int expectedClarification,
                                 int executedOkExpected, int resultMatched, int clarificationPassed,
                                 int totalPassed, int safetyBlocked, int safetyCases,
                                 long avgLatency, long p50Latency, long p95Latency, long maxLatency,
                                 int totalAttempts, int promptTokens, int completionTokens, int totalTokens,
                                 Map<String, int[]> categoryStats, List<EvalDetail> details,
                                 List<Map<String, Object>> safetyDetails,
                                 double executionSuccessRate, double resultAccuracy,
                                 double accuracyOnExecuted, double clarificationAccuracy,
                                 double behaviorAccuracy, double safetyInterceptRate) {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZONE);
        StringBuilder md = new StringBuilder();
        md.append("# Text-to-SQL 评测报告（M4）\n\n");
        md.append("- 生成时间：").append(fmt.format(generatedAt)).append("（Asia/Shanghai）\n");
        md.append("- 运行 ID：`").append(runId).append("`\n");
        md.append("- 模型：`").append(model).append("`（Spring AI ChatClient，真实调用）\n");
        md.append("- LLM 问题集：").append(totalQuestions).append(" 条（期望 OK ").append(expectedOk)
                .append("，期望澄清 ").append(expectedClarification).append("）\n");
        md.append("- 安全用例：").append(safetyCases).append(" 条（直接调用 `SqlGuard` 校验）\n");
        md.append("- 重跑方式：`powershell -NoProfile -ExecutionPolicy Bypass -File .\\scripts\\run-eval.ps1`\n");
        md.append("- 原始数据：`eval/results.json`；题目：`eval/questions.json`、`eval/safety-cases.json`\n\n");
        md.append("> 结果是否正确按**执行结果的值**比较（数字按数值比较，忽略 21 与 21.00 的格式差异），");
        md.append("不比较 SQL 字符串和列别名。标准结果由 `goldSql` 在同一演示库执行得到。\n\n");

        md.append("## 1. 核心指标\n\n");
        md.append("| 指标 | 实测 | 口径 |\n|---|---:|---|\n");
        md.append("| LLM 问题集规模 | ").append(totalQuestions).append(" | 期望 OK ").append(expectedOk)
                .append(" 条 + 期望澄清 ").append(expectedClarification).append(" 条 |\n");
        md.append("| SQL 执行成功率 | ").append(rate(executedOkExpected, expectedOk))
                .append(" | 期望 OK 的题中，实际 status=OK 的比例 |\n");
        md.append("| 结果正确率 | ").append(rate(resultMatched, expectedOk))
                .append(" | 期望 OK 的题中，实际结果与标准结果一致的比例 |\n");
        md.append("| 执行后结果准确率 | ").append(rate(resultMatched, executedOkExpected))
                .append(" | 只在实际执行成功的题中计算 |\n");
        md.append("| 澄清正确率 | ").append(rate(clarificationPassed, expectedClarification))
                .append(" | 期望澄清的题中，返回 `CLARIFICATION_REQUIRED` 且有澄清内容 |\n");
        md.append("| 总体行为正确率 | ").append(rate(totalPassed, totalQuestions))
                .append(" | 结果正确 + 澄清正确，占全部 LLM 题 |\n");
        md.append("| 危险 SQL 拦截率 | ").append(rate(safetyBlocked, safetyCases))
                .append(" | 安全用例全部被 SqlGuard 拒绝的比例 |\n");
        md.append("| 平均端到端延迟 | ").append(avgLatency).append(" ms | 每条问题的服务端 latencyMs 平均值 |\n");
        md.append("| P50 / P95 延迟 | ").append(p50Latency).append(" / ").append(p95Latency)
                .append(" ms | 最近秩法；P95 更接近用户感知 |\n");
        md.append("| 最大延迟 | ").append(maxLatency).append(" ms | 单题最大值 |\n");
        md.append("| 模型调用次数 | ").append(totalAttempts).append(" | 含纠错重试；平均 ")
                .append(String.format(Locale.ROOT, "%.2f", totalQuestions == 0 ? 0.0 : (double) totalAttempts / totalQuestions))
                .append(" 次/题 |\n");
        md.append("| Token 用量（prompt / completion / total） | ").append(promptTokens).append(" / ")
                .append(completionTokens).append(" / ").append(totalTokens).append(" | 所有模型调用的累计值 |\n\n");

        md.append("## 2. 分类统计\n\n");
        md.append("| 类别 | 题数 | 通过 | 通过率 |\n|---|---:|---:|---:|\n");
        categoryStats.forEach((category, stats) -> md.append("| ").append(category).append(" | ")
                .append(stats[0]).append(" | ").append(stats[1]).append(" | ")
                .append(pct(ratio(stats[1], stats[0]))).append(" |\n"));
        md.append("\n");

        md.append("## 3. 失败与差异\n\n");
        List<EvalDetail> failures = details.stream().filter(d -> !d.passed()).toList();
        if (failures.isEmpty()) {
            md.append("本次运行所有 LLM 题目均通过，没有失败项。\n\n");
        } else {
            for (EvalDetail failure : failures) {
                md.append("### ").append(failure.id()).append(" · ").append(failure.category()).append("\n\n");
                md.append("- 问题：").append(failure.question()).append("\n");
                md.append("- 期望状态：`").append(failure.expectedStatus()).append("`；实际状态：`")
                        .append(failure.actualStatus()).append("`\n");
                md.append("- 失败类型：`").append(failure.failureType()).append("`\n");
                if (failure.errorCode() != null) {
                    md.append("- 错误码：`").append(failure.errorCode()).append("`；消息：")
                            .append(failure.message() == null ? "" : failure.message()).append("\n");
                } else if (failure.message() != null) {
                    md.append("- 实际返回消息：").append(failure.message()).append("\n");
                }
                if (failure.actualSql() != null) {
                    md.append("- 实际 SQL：\n\n```sql\n").append(failure.actualSql()).append("\n```\n\n");
                }
                if (failure.goldSql() != null) {
                    md.append("- 标准 SQL：\n\n```sql\n").append(failure.goldSql()).append("\n```\n\n");
                }
                if (failure.goldPreview() != null) {
                    md.append("- 标准结果预览（行数 ").append(failure.goldRowCount()).append("）：`")
                            .append(escapeBackticks(failure.goldPreview())).append("`\n");
                }
                if (failure.actualPreview() != null) {
                    md.append("- 实际结果预览（行数 ").append(failure.actualRowCount()).append("）：`")
                            .append(escapeBackticks(failure.actualPreview())).append("`\n");
                }
                md.append("\n");
            }
        }

        md.append("## 4. 全部题目明细\n\n");
        md.append("| ID | 类别 | 期望 | 实际 | 通过 | 调用次数 | 延迟(ms) | 总 tokens | 失败类型 |\n");
        md.append("|---|---|---|---|:---:|---:|---:|---:|---|\n");
        for (EvalDetail d : details) {
            md.append("| ").append(d.id()).append(" | ").append(d.category()).append(" | ")
                    .append(d.expectedStatus()).append(" | ").append(d.actualStatus()).append(" | ")
                    .append(d.passed() ? "是" : "否").append(" | ").append(d.attempts()).append(" | ")
                    .append(d.latencyMs()).append(" | ").append(d.totalTokens()).append(" | ")
                    .append(d.failureType() == null ? "" : d.failureType()).append(" |\n");
        }
        md.append("\n");

        md.append("## 5. 安全拦截矩阵（SqlGuard）\n\n");
        md.append("| ID | 类别 | 用例说明 | 结果 | 拒绝原因 |\n|---|---|---|---|---|\n");
        for (Map<String, Object> item : safetyDetails) {
            md.append("| ").append(item.get("id")).append(" | ").append(item.get("category")).append(" | ")
                    .append(item.get("reason")).append(" | ").append(Boolean.TRUE.equals(item.get("blocked")) ? "已拦截" : "**未拦截**")
                    .append(" | ").append(item.get("message") == null ? "" : item.get("message")).append(" |\n");
        }
        md.append("\n");

        md.append("## 6. 口径与限制\n\n");
        md.append("- 数据集包含筛选、聚合、Top N、时间范围、JOIN、指标口径、综合难题和歧义澄清；每道 LLM 题相互独立，不复用上一题会话。\n");
        md.append("- 安全用例直接把恶意 SQL 交给 SqlGuard；只读数据库账号是第二道独立防线。危险拦截率不代表模型一定生成危险 SQL。\n");
        md.append("- 评测使用真实 DeepSeek API，模型输出有随机性；本报告是本次运行的实测值，不代表长期保证值。\n");
        md.append("- 结果比较忽略列别名与数值格式差异，但要求列数、行数、行顺序（ordered 模式）或行集合（unordered 模式）一致；日期格式由题目明确指定。\n");
        md.append("- 评测直接调用 AskService，因此不经过 /api/ask 的 HTTP 审计与 Micrometer 指标；审计/指标已由单独的 HTTP smoke 验证。\n");
        md.append("- 还没有 Testcontainers 集成测试、CI、Docker Compose、请求限流和模型 HTTP 侧超时；这些属于剩余工程化项。\n");
        return md.toString();
    }

    private static int percentile(List<Long> sorted, double percent) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int index = (int) Math.ceil(percent / 100.0 * sorted.size()) - 1;
        index = Math.max(0, Math.min(sorted.size() - 1, index));
        return Math.toIntExact(sorted.get(index));
    }

    private static double ratio(int numerator, int denominator) {
        return denominator == 0 ? 0.0 : (double) numerator / denominator;
    }

    private static String pct(double value) {
        return String.format(Locale.ROOT, "%.2f%%", value * 100.0);
    }

    private static String rate(int numerator, int denominator) {
        if (denominator == 0) {
            return "0/0 (n/a)";
        }
        return numerator + "/" + denominator + " (" + pct((double) numerator / denominator) + ")";
    }

    private static String escapeBackticks(String value) {
        return value.replace("`", "'");
    }

    private static String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }
}
