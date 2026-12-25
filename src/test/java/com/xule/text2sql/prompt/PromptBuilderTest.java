package com.xule.text2sql.prompt;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.xule.text2sql.conversation.ConversationTurn;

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

    @Test
    void includesConversationHistoryInUserPrompt() {
        PromptBuilder builder = new PromptBuilder();
        String prompt = builder.buildUserPrompt(
                "只看上海的客户",
                List.of(new ConversationTurn(
                        "2025 年 10 月销售额最高的 5 个商品是什么？",
                        "SELECT p.name, SUM(oi.quantity * oi.unit_price) sales_amount FROM orders o JOIN order_items oi ON oi.order_id = o.id JOIN products p ON p.id = oi.product_id GROUP BY p.id, p.name")));

        assertThat(prompt).contains("已执行的 SQL");
        assertThat(prompt).contains("2025 年 10 月销售额最高的 5 个商品是什么？");
        assertThat(prompt).contains("当前用户问题");
        assertThat(prompt).contains("只看上海的客户");
    }

    @Test
    void correctionPromptContainsErrorAndFailedSql() {
        PromptBuilder builder = new PromptBuilder();
        String prompt = builder.buildCorrectionPrompt(
                "有效订单数是多少？", "SELECT wrong_column FROM orders", "Unknown column 'wrong_column'");

        assertThat(prompt).contains("wrong_column");
        assertThat(prompt).contains("Unknown column");
        assertThat(prompt).contains("有效订单数是多少？");
    }
}
