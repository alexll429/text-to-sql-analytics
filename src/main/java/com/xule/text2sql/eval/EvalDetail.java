package com.xule.text2sql.eval;

/**
 * One evaluated question. Gold and actual previews are short JSON strings so a
 * failed result can be diagnosed without re-running the model.
 */
public record EvalDetail(
        String id,
        String category,
        String question,
        String expectedStatus,
        String actualStatus,
        boolean passed,
        String failureType,
        String goldSql,
        String actualSql,
        String goldPreview,
        String actualPreview,
        Integer goldRowCount,
        Integer actualRowCount,
        String errorCode,
        String message,
        Integer attempts,
        Integer promptTokens,
        Integer completionTokens,
        Integer totalTokens,
        Long latencyMs) {
}
