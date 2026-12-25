package com.xule.text2sql.ask;

/**
 * Per-request usage across all model attempts (including correction retries).
 */
public record RunStats(int attempts, int promptTokens, int completionTokens, int totalTokens) {

    public static final RunStats NONE = new RunStats(0, 0, 0, 0);
}
