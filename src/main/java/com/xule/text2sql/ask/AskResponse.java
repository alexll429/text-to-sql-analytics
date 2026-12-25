package com.xule.text2sql.ask;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.xule.text2sql.query.QueryResult;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AskResponse(
        String traceId,
        String conversationId,
        String status,
        String question,
        String sql,
        List<String> columns,
        List<Map<String, Object>> rows,
        Integer rowCount,
        Boolean truncated,
        String explanation,
        String errorCode,
        String message,
        Integer attempts,
        Integer promptTokens,
        Integer completionTokens,
        Integer totalTokens,
        Long latencyMs) {

    public static AskResponse success(String traceId, String conversationId, String question, String sql,
                                      QueryResult result, RunStats stats, long latencyMs) {
        String explanation = "已执行只读查询，返回 " + result.rows().size() + " 行。"
                + "结果来自 MySQL 的实际查询；请以表格数据和展示的 SQL 为准。";
        return new AskResponse(traceId, conversationId, "OK", question, sql, result.columns(), result.rows(),
                result.rows().size(), result.truncated(), explanation, null, null,
                stats.attempts(), stats.promptTokens(), stats.completionTokens(), stats.totalTokens(),
                latencyMs);
    }

    public static AskResponse blocked(String traceId, String conversationId, String question, String sql,
                                      String errorCode, String message, RunStats stats, long latencyMs) {
        return new AskResponse(traceId, conversationId, "BLOCKED", question, sql, null, null, null, null,
                null, errorCode, message,
                stats.attempts(), stats.promptTokens(), stats.completionTokens(), stats.totalTokens(),
                latencyMs);
    }

    public static AskResponse clarification(String traceId, String conversationId, String question,
                                            String clarification, RunStats stats, long latencyMs) {
        return new AskResponse(traceId, conversationId, "CLARIFICATION_REQUIRED", question, null, null, null,
                null, null, null, "CLARIFICATION_REQUIRED", clarification,
                stats.attempts(), stats.promptTokens(), stats.completionTokens(), stats.totalTokens(),
                latencyMs);
    }

    public static AskResponse error(String traceId, String conversationId, String question, String errorCode,
                                    String message, RunStats stats, long latencyMs) {
        return new AskResponse(traceId, conversationId, "ERROR", question, null, null, null, null, null,
                null, errorCode, message,
                stats.attempts(), stats.promptTokens(), stats.completionTokens(), stats.totalTokens(),
                latencyMs);
    }
}
