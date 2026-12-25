package com.xule.text2sql.eval;

public record EvalQuestion(
        String id,
        String category,
        String question,
        String expectedStatus,
        String goldSql,
        String compare,
        String notes) {
}
