package com.xule.text2sql.llm;

public interface SqlGenerator {

    /**
     * Returns the raw model output (usually a SQL statement, possibly with a
     * Markdown code fence). Callers must extract and validate it before use.
     */
    GenerationResult generateSql(String systemPrompt, String userPrompt);
}
