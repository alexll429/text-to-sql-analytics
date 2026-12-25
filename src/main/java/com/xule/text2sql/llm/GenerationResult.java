package com.xule.text2sql.llm;

/**
 * Raw model output plus the usage reported by the provider (zero when a
 * deterministic test stub is used).
 */
public record GenerationResult(String content, int promptTokens, int completionTokens, int totalTokens) {

    public static GenerationResult contentOnly(String content) {
        return new GenerationResult(content, 0, 0, 0);
    }
}
