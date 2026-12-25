package com.xule.text2sql.ask;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.stereotype.Service;

import com.xule.text2sql.guard.GuardResult;
import com.xule.text2sql.guard.SqlExtractor;
import com.xule.text2sql.guard.SqlGuard;
import com.xule.text2sql.llm.LlmGenerationException;
import com.xule.text2sql.llm.LlmUnavailableException;
import com.xule.text2sql.llm.SqlGenerator;
import com.xule.text2sql.prompt.PromptBuilder;
import com.xule.text2sql.query.QueryResult;
import com.xule.text2sql.query.QueryService;
import com.xule.text2sql.schema.SchemaService;

/**
 * M2 orchestration: question -> schema/prompt -> model -> SQL extract ->
 * SqlGuard -> read-only execution -> response. Deliberately stops before
 * multi-turn memory, evaluator, and free-form LLM explanations (M3+).
 */
@Service
public class AskService {

    private static final Logger log = LoggerFactory.getLogger(AskService.class);

    private final SchemaService schemaService;
    private final PromptBuilder promptBuilder;
    private final SqlGenerator sqlGenerator;
    private final SqlGuard sqlGuard;
    private final QueryService queryService;

    public AskService(SchemaService schemaService, PromptBuilder promptBuilder,
                      SqlGenerator sqlGenerator, SqlGuard sqlGuard, QueryService queryService) {
        this.schemaService = schemaService;
        this.promptBuilder = promptBuilder;
        this.sqlGenerator = sqlGenerator;
        this.sqlGuard = sqlGuard;
        this.queryService = queryService;
    }

    public AskResponse ask(AskRequest request) {
        long started = System.nanoTime();
        String traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        MDC.put("traceId", traceId);
        try {
            String schema = schemaService.describeSchema();
            String systemPrompt = promptBuilder.buildSystemPrompt(schema);
            String raw = sqlGenerator.generateSql(systemPrompt, promptBuilder.buildUserPrompt(request.question()));

            String trimmed = raw == null ? "" : raw.trim();
            if (trimmed.regionMatches(true, 0, "CLARIFY:", 0, 8)) {
                String clarification = trimmed.substring(8).trim();
                return AskResponse.clarification(traceId, request.question(),
                        clarification.isBlank() ? "请补充时间范围、指标或查询对象。" : clarification,
                        elapsedMs(started));
            }

            String sql = SqlExtractor.extract(raw);
            if (sql == null || sql.isBlank()) {
                return AskResponse.error(traceId, request.question(), "LLM_INVALID_OUTPUT",
                        "模型没有返回有效 SQL。", elapsedMs(started));
            }

            GuardResult guard = sqlGuard.validate(sql);
            if (!guard.allowed()) {
                log.warn("ask blocked traceId={} reason={} sql={}", traceId, guard.message(), sql);
                return AskResponse.blocked(traceId, request.question(), sql,
                        guard.errorCode(), guard.message(), elapsedMs(started));
            }

            QueryResult result = queryService.execute(guard.sql());
            log.info("ask ok traceId={} rows={} truncated={} latencyMs={}",
                    traceId, result.rows().size(), result.truncated(), elapsedMs(started));
            return AskResponse.success(traceId, request.question(), sql, result, elapsedMs(started));
        } catch (LlmUnavailableException e) {
            log.warn("ask llm unavailable traceId={} message={}", traceId, e.getMessage());
            return AskResponse.error(traceId, request.question(), "LLM_UNAVAILABLE",
                    e.getMessage(), elapsedMs(started));
        } catch (LlmGenerationException e) {
            log.warn("ask llm failed traceId={} message={}", traceId, e.getMessage());
            return AskResponse.error(traceId, request.question(), "LLM_FAILED",
                    "调用大模型失败，请稍后重试。", elapsedMs(started));
        } catch (DataAccessException e) {
            String code = e instanceof QueryTimeoutException ? "QUERY_TIMEOUT" : "QUERY_FAILED";
            log.warn("ask query failed traceId={} code={} message={}", traceId, code, e.getMessage());
            return AskResponse.error(traceId, request.question(), code,
                    "QUERY_FAILED".equals(code) ? "SQL 执行失败，已停止。" : "查询超时，已中止。",
                    elapsedMs(started));
        } catch (Exception e) {
            log.error("ask internal error traceId={}", traceId, e);
            return AskResponse.error(traceId, request.question(), "INTERNAL_ERROR",
                    "系统处理失败，请稍后重试。", elapsedMs(started));
        } finally {
            MDC.remove("traceId");
        }
    }

    private static long elapsedMs(long started) {
        return (System.nanoTime() - started) / 1_000_000L;
    }
}
