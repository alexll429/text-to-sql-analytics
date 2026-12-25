package com.xule.text2sql.ask;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.stereotype.Service;

import com.xule.text2sql.conversation.ConversationStore;
import com.xule.text2sql.conversation.ConversationTurn;
import com.xule.text2sql.guard.GuardResult;
import com.xule.text2sql.guard.SqlExtractor;
import com.xule.text2sql.guard.SqlGuard;
import com.xule.text2sql.llm.GenerationResult;
import com.xule.text2sql.llm.LlmGenerationException;
import com.xule.text2sql.llm.LlmUnavailableException;
import com.xule.text2sql.llm.SqlGenerator;
import com.xule.text2sql.prompt.PromptBuilder;
import com.xule.text2sql.query.QueryResult;
import com.xule.text2sql.query.QueryService;
import com.xule.text2sql.schema.SchemaService;

/**
 * M2/M3 orchestration:
 * question -> schema/prompt (+ in-memory recent turns) -> model -> SQL extract
 * -> SqlGuard -> read-only execution -> response.
 *
 * A database execution error is sent back to the model for up to two
 * corrections. Every candidate SQL goes through SqlGuard again before it can
 * be executed. Only successful turns are stored in conversation memory.
 * Token usage and attempt count are accumulated across correction retries.
 */
@Service
public class AskService {

    private static final Logger log = LoggerFactory.getLogger(AskService.class);
    private static final int MAX_ATTEMPTS = 3; // first attempt + two corrections

    private final SchemaService schemaService;
    private final PromptBuilder promptBuilder;
    private final SqlGenerator sqlGenerator;
    private final SqlGuard sqlGuard;
    private final QueryService queryService;
    private final ConversationStore conversationStore;

    public AskService(SchemaService schemaService, PromptBuilder promptBuilder,
                      SqlGenerator sqlGenerator, SqlGuard sqlGuard,
                      QueryService queryService, ConversationStore conversationStore) {
        this.schemaService = schemaService;
        this.promptBuilder = promptBuilder;
        this.sqlGenerator = sqlGenerator;
        this.sqlGuard = sqlGuard;
        this.queryService = queryService;
        this.conversationStore = conversationStore;
    }

    public AskResponse ask(AskRequest request) {
        long started = System.nanoTime();
        String traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        MDC.put("traceId", traceId);
        String question = request.question();
        String conversationId = request.conversationId();
        if (conversationId == null || conversationId.isBlank()) {
            conversationId = traceId;
        }
        conversationId = conversationId.trim();
        UsageTracker tracker = new UsageTracker();

        try {
            String schema = schemaService.describeSchema();
            String systemPrompt = promptBuilder.buildSystemPrompt(schema);
            List<ConversationTurn> history = conversationStore.recent(conversationId);
            String firstUserPrompt = promptBuilder.buildUserPrompt(question, history);

            String lastSql = null;
            String lastError = null;
            for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
                String userPrompt = attempt == 1
                        ? firstUserPrompt
                        : promptBuilder.buildCorrectionPrompt(question, lastSql, lastError);

                tracker.beginAttempt();
                GenerationResult generation = sqlGenerator.generateSql(systemPrompt, userPrompt);
                tracker.addUsage(generation);
                String raw = generation.content();
                String trimmed = raw == null ? "" : raw.trim();
                if (trimmed.regionMatches(true, 0, "CLARIFY:", 0, 8)
                        || trimmed.regionMatches(true, 0, "CLARIFY：", 0, 8)) {
                    String clarification = trimmed.substring(8).trim();
                    return AskResponse.clarification(traceId, conversationId, question,
                            clarification.isBlank() ? "请补充时间范围、指标或查询对象。" : clarification,
                            tracker.snapshot(), elapsedMs(started));
                }

                String sql = SqlExtractor.extract(raw);
                if (sql == null || sql.isBlank()) {
                    return AskResponse.error(traceId, conversationId, question, "LLM_INVALID_OUTPUT",
                            "模型没有返回有效 SQL。", tracker.snapshot(), elapsedMs(started));
                }

                GuardResult guard = sqlGuard.validate(sql);
                if (!guard.allowed()) {
                    log.warn("ask blocked traceId={} conversationId={} attempt={} reason={} sql={}",
                            traceId, conversationId, attempt, guard.message(), sql);
                    return AskResponse.blocked(traceId, conversationId, question, sql,
                            guard.errorCode(), guard.message(), tracker.snapshot(), elapsedMs(started));
                }
                lastSql = sql;

                try {
                    QueryResult result = queryService.execute(guard.sql());
                    conversationStore.add(conversationId, new ConversationTurn(question, sql));
                    log.info("ask ok traceId={} conversationId={} attempt={} rows={} truncated={} promptTokens={} completionTokens={} latencyMs={}",
                            traceId, conversationId, attempt, result.rows().size(), result.truncated(),
                            tracker.promptTokens, tracker.completionTokens, elapsedMs(started));
                    return AskResponse.success(traceId, conversationId, question, sql, result,
                            tracker.snapshot(), elapsedMs(started));
                } catch (QueryTimeoutException e) {
                    log.warn("ask query timeout traceId={} conversationId={} attempt={}",
                            traceId, conversationId, attempt);
                    return AskResponse.error(traceId, conversationId, question, "QUERY_TIMEOUT",
                            "查询超时，已中止。", tracker.snapshot(), elapsedMs(started));
                } catch (DataAccessException e) {
                    lastError = safeErrorMessage(e);
                    log.warn("ask query failed traceId={} conversationId={} attempt={} error={}",
                            traceId, conversationId, attempt, lastError);
                    if (attempt == MAX_ATTEMPTS) {
                        return AskResponse.error(traceId, conversationId, question, "QUERY_FAILED",
                                "SQL 执行失败，已重试 " + (MAX_ATTEMPTS - 1) + " 次仍未成功。",
                                tracker.snapshot(), elapsedMs(started));
                    }
                }
            }
            return AskResponse.error(traceId, conversationId, question, "INTERNAL_ERROR",
                    "系统处理失败，请稍后重试。", tracker.snapshot(), elapsedMs(started));
        } catch (LlmUnavailableException e) {
            log.warn("ask llm unavailable traceId={} message={}", traceId, e.getMessage());
            return AskResponse.error(traceId, conversationId, question, "LLM_UNAVAILABLE",
                    e.getMessage(), tracker.snapshot(), elapsedMs(started));
        } catch (LlmGenerationException e) {
            log.warn("ask llm failed traceId={} message={}", traceId, e.getMessage());
            return AskResponse.error(traceId, conversationId, question, "LLM_FAILED",
                    "调用大模型失败，请稍后重试。", tracker.snapshot(), elapsedMs(started));
        } catch (DataAccessException e) {
            String code = e instanceof QueryTimeoutException ? "QUERY_TIMEOUT" : "QUERY_FAILED";
            log.warn("ask infrastructure query failed traceId={} code={} message={}", traceId, code, e.getMessage());
            return AskResponse.error(traceId, conversationId, question, code,
                    "QUERY_FAILED".equals(code) ? "SQL 执行失败，已停止。" : "查询超时，已中止。",
                    tracker.snapshot(), elapsedMs(started));
        } catch (Exception e) {
            log.error("ask internal error traceId={}", traceId, e);
            return AskResponse.error(traceId, conversationId, question, "INTERNAL_ERROR",
                    "系统处理失败，请稍后重试。", tracker.snapshot(), elapsedMs(started));
        } finally {
            MDC.remove("traceId");
        }
    }

    private static String safeErrorMessage(DataAccessException e) {
        Throwable cause = e.getMostSpecificCause();
        String message = cause == null ? e.getMessage() : cause.getMessage();
        if (message == null) {
            message = e.getClass().getSimpleName();
        }
        message = message.replaceAll("\\s+", " ").trim();
        if (message.length() > 500) {
            message = message.substring(0, 500);
        }
        return message;
    }

    private static long elapsedMs(long started) {
        return (System.nanoTime() - started) / 1_000_000L;
    }

    private static final class UsageTracker {
        private int attempts;
        private int promptTokens;
        private int completionTokens;
        private int totalTokens;

        void beginAttempt() {
            attempts++;
        }

        void addUsage(GenerationResult generation) {
            promptTokens += generation.promptTokens();
            completionTokens += generation.completionTokens();
            totalTokens += generation.totalTokens();
        }

        RunStats snapshot() {
            return new RunStats(attempts, promptTokens, completionTokens, totalTokens);
        }
    }
}
