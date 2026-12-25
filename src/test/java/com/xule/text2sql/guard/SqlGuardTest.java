package com.xule.text2sql.guard;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.xule.text2sql.config.Text2SqlProperties;

class SqlGuardTest {

    private SqlGuard guard;

    @BeforeEach
    void setUp() {
        Text2SqlProperties properties = new Text2SqlProperties();
        properties.setAllowedSchema("analytics_demo");
        properties.setAllowedTables(List.of("customers", "products", "orders", "order_items"));
        properties.setMaxRows(200);
        properties.setMaxSqlLength(4000);
        guard = new SqlGuard(properties);
    }

    @Test
    void allowsSelectOnWhitelistedTableAndAddsOuterLimit() {
        GuardResult result = guard.validate("SELECT COUNT(*) AS cnt FROM orders WHERE status = 'PAID'");

        assertThat(result.allowed()).isTrue();
        assertThat(result.sql()).contains("LIMIT 201");
        assertThat(result.sql()).contains("FROM orders");
    }

    @Test
    void allowsJoinAcrossWhitelistedTables() {
        String sql = "SELECT p.name, SUM(oi.quantity * oi.unit_price) AS sales FROM orders o "
                + "JOIN order_items oi ON oi.order_id = o.id "
                + "JOIN products p ON p.id = oi.product_id "
                + "WHERE o.status = 'PAID' GROUP BY p.name";

        GuardResult result = guard.validate(sql);

        assertThat(result.allowed()).isTrue();
    }

    @Test
    void allowsSchemaQualifiedWhitelistedTable() {
        GuardResult result = guard.validate("SELECT * FROM analytics_demo.orders");
        assertThat(result.allowed()).isTrue();
    }

    @Test
    void blocksUpdate() {
        GuardResult result = guard.validate("UPDATE orders SET status = 'PAID' WHERE id = 1");
        assertThat(result.allowed()).isFalse();
        assertThat(result.errorCode()).isEqualTo("SQL_BLOCKED");
    }

    @Test
    void blocksDelete() {
        assertThat(guard.validate("DELETE FROM orders WHERE id = 1").allowed()).isFalse();
    }

    @Test
    void blocksDrop() {
        assertThat(guard.validate("DROP TABLE orders").allowed()).isFalse();
    }

    @Test
    void blocksMultiStatement() {
        assertThat(guard.validate("SELECT 1; DROP TABLE orders").allowed()).isFalse();
        assertThat(guard.validate("SELECT COUNT(*) FROM orders; SELECT COUNT(*) FROM products").allowed()).isFalse();
    }

    @Test
    void blocksSystemSchema() {
        assertThat(guard.validate("SELECT * FROM information_schema.tables").allowed()).isFalse();
        assertThat(guard.validate("SELECT * FROM mysql.user").allowed()).isFalse();
    }

    @Test
    void blocksUnknownTable() {
        assertThat(guard.validate("SELECT * FROM secrets").allowed()).isFalse();
    }

    @Test
    void blocksDangerousSyntaxAndFunctions() {
        assertThat(guard.validate("SELECT * FROM orders INTO OUTFILE 'C:/tmp/a.txt'").allowed()).isFalse();
        assertThat(guard.validate("SELECT * FROM orders FOR UPDATE").allowed()).isFalse();
        assertThat(guard.validate("SELECT SLEEP(1)").allowed()).isFalse();
        assertThat(guard.validate("SELECT LOAD_FILE('C:/windows/win.ini')").allowed()).isFalse();
    }

    @Test
    void blocksUnparseableSql() {
        assertThat(guard.validate("SELEC bad syntax").allowed()).isFalse();
        assertThat(guard.validate("   ").allowed()).isFalse();
    }

    @Test
    void acceptsTrailingSemicolonButStripsIt() {
        GuardResult result = guard.validate("SELECT * FROM customers;");
        assertThat(result.allowed()).isTrue();
        assertThat(result.sql()).doesNotContain(";");
    }
}
