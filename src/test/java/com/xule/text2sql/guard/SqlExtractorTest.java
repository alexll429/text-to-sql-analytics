package com.xule.text2sql.guard;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SqlExtractorTest {

    @Test
    void extractsSqlFromFencedBlock() {
        String raw = "```sql\nSELECT COUNT(*) FROM orders\n```";
        assertThat(SqlExtractor.extract(raw)).isEqualTo("SELECT COUNT(*) FROM orders");
    }

    @Test
    void extractsSqlFromPlainBlock() {
        String raw = "```\nSELECT 1\n```";
        assertThat(SqlExtractor.extract(raw)).isEqualTo("SELECT 1");
    }

    @Test
    void returnsPlainSqlUnchanged() {
        String raw = "  SELECT * FROM customers  ";
        assertThat(SqlExtractor.extract(raw)).isEqualTo("SELECT * FROM customers");
    }

    @Test
    void returnsNullForNullInput() {
        assertThat(SqlExtractor.extract(null)).isNull();
    }
}
