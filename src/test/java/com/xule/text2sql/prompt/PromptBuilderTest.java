package com.xule.text2sql.prompt;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PromptBuilderTest {

    @Test
    void injectsSchemaMetricsAndExamples() {
        PromptBuilder builder = new PromptBuilder();
        String prompt = builder.buildSystemPrompt("orders(id BIGINT PK, status VARCHAR(16))");

        assertThat(prompt).contains("orders(id BIGINT PK, status VARCHAR(16))");
        assertThat(prompt).contains("有效订单");
        assertThat(prompt).contains("2025 年 10 月销售额最高的 5 个商品");
        assertThat(prompt).doesNotContain("{{SCHEMA}}", "{{METRICS}}", "{{FEW_SHOT}}");
    }
}
