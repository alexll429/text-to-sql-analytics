package com.xule.text2sql.demo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * M1 / Week 1 smoke endpoint: execute one fixed, hand-written SQL.
 *
 * <p>This is deliberately NOT the model-driven /api/ask endpoint. It proves the
 * read-only MySQL account and the demo data work before we introduce an LLM.
 * In M2 this fixed query will be replaced by the guarded Text-to-SQL pipeline.
 */
@RestController
@RequestMapping("/api/demo")
public class DemoQueryController {

    private static final String TOP_PRODUCTS_SQL = """
            SELECT p.id AS product_id,
                   p.name AS product_name,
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
            """.strip();

    private final JdbcTemplate jdbcTemplate;

    public DemoQueryController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/top-products")
    public Map<String, Object> topProducts() {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(TOP_PRODUCTS_SQL);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("description", "2025-10 有效订单（PAID）销售额 Top 5 商品（M1 固定 SQL 验证）");
            body.put("sql", TOP_PRODUCTS_SQL);
            body.put("rowCount", rows.size());
            body.put("rows", rows);
            return body;
        } catch (DataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "数据库暂不可用：请确认已执行 db/init.sql、db/seed.sql，且 DB_USERNAME/DB_PASSWORD 正确。",
                    ex);
        }
    }
}
