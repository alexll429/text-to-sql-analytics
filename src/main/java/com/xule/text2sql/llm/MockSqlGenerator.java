package com.xule.text2sql.llm;

import java.util.Locale;

import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Local smoke-test helper, NOT a real LLM implementation.
 * Activate only with SPRING_PROFILES_ACTIVE=mock-llm to exercise the M2
 * ask -> guard -> read-only query path without an API key.
 */
@Component
@Primary
@Profile("mock-llm")
public class MockSqlGenerator implements SqlGenerator {

    private static final String TOP_PRODUCTS_SQL = """
            SELECT p.name AS product_name,
                   SUM(oi.quantity * oi.unit_price) AS sales_amount
            FROM orders o
            JOIN order_items oi ON oi.order_id = o.id
            JOIN products p ON p.id = oi.product_id
            WHERE o.status = 'PAID'
              AND o.created_at >= '2025-10-01 00:00:00'
              AND o.created_at < '2025-11-01 00:00:00'
            GROUP BY p.id, p.name
            ORDER BY sales_amount DESC
            LIMIT 5
            """;

    @Override
    public GenerationResult generateSql(String systemPrompt, String userPrompt) {
        String question = userPrompt == null ? "" : userPrompt.toLowerCase(Locale.ROOT);
        if (question.contains("最高") || question.contains("top") || question.contains("销售额")) {
            return GenerationResult.contentOnly(TOP_PRODUCTS_SQL);
        }
        return GenerationResult.contentOnly(
                "SELECT COUNT(DISTINCT id) AS paid_order_count FROM orders WHERE status = 'PAID'");
    }
}
