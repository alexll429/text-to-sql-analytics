package com.xule.text2sql.eval;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.xule.text2sql.query.QueryResult;

class ResultComparatorTest {

    @Test
    void scalarComparesValueIgnoringColumnAliasAndNumericScale() {
        QueryResult gold = result(List.of("order_count"), List.of(Map.of("order_count", 21L)));
        QueryResult actual = result(List.of("cnt"), List.of(Map.of("cnt", new BigDecimal("21.00"))));

        assertThat(ResultComparator.matches(gold, actual, "scalar")).isTrue();
    }

    @Test
    void orderedComparesValuesAndRowOrder() {
        QueryResult gold = result(List.of("name", "amount"),
                List.of(row("name", "蓝牙音箱", "amount", new BigDecimal("2844.30")),
                        row("name", "蓝牙耳机", "amount", new BigDecimal("1516.20"))));
        QueryResult same = result(List.of("product_name", "sales_amount"),
                List.of(row("product_name", "蓝牙音箱", "sales_amount", 2844.3),
                        row("product_name", "蓝牙耳机", "sales_amount", 1516.2)));
        QueryResult swapped = result(List.of("name", "amount"),
                List.of(row("name", "蓝牙耳机", "amount", new BigDecimal("1516.20")),
                        row("name", "蓝牙音箱", "amount", new BigDecimal("2844.30"))));

        assertThat(ResultComparator.matches(gold, same, "ordered")).isTrue();
        assertThat(ResultComparator.matches(gold, swapped, "ordered")).isFalse();
    }

    @Test
    void unorderedIgnoresRowOrderButNotColumnOrder() {
        QueryResult gold = result(List.of("status", "cnt"),
                List.of(row("status", "PAID", "cnt", 80L), row("status", "REFUNDED", "cnt", 10L)));
        QueryResult reordered = result(List.of("status", "cnt"),
                List.of(row("status", "REFUNDED", "cnt", 10L), row("status", "PAID", "cnt", 80L)));
        QueryResult columnsSwapped = result(List.of("cnt", "status"),
                List.of(row("cnt", 80L, "status", "PAID"), row("cnt", 10L, "status", "REFUNDED")));

        assertThat(ResultComparator.matches(gold, reordered, "unordered")).isTrue();
        assertThat(ResultComparator.matches(gold, columnsSwapped, "unordered")).isFalse();
    }

    @Test
    void rejectsDifferentRowOrColumnCounts() {
        QueryResult gold = result(List.of("cnt"), List.of(Map.of("cnt", 21L)));
        QueryResult extraColumn = result(List.of("cnt", "label"),
                List.of(row("cnt", 21L, "label", "x")));
        QueryResult missingRow = result(List.of("cnt"), List.of());

        assertThat(ResultComparator.matches(gold, extraColumn, "scalar")).isFalse();
        assertThat(ResultComparator.matches(gold, missingRow, "scalar")).isFalse();
        assertThat(ResultComparator.matches(gold, gold, "unknown")).isFalse();
    }

    @Test
    void handlesNullsAndScalarShape() {
        Map<String, Object> nullRow = new LinkedHashMap<>();
        nullRow.put("x", null);
        QueryResult gold = result(List.of("x"), List.of(nullRow));
        QueryResult actual = result(List.of("x"), List.of(nullRow));

        assertThat(ResultComparator.matches(gold, actual, "scalar")).isTrue();

        QueryResult twoColumns = result(List.of("x", "y"), List.of(row("x", null, "y", 1)));
        assertThat(ResultComparator.matches(gold, twoColumns, "scalar")).isFalse();
    }

    private static QueryResult result(List<String> columns, List<Map<String, Object>> rows) {
        return new QueryResult(columns, rows, false);
    }

    private static Map<String, Object> row(Object... keyValues) {
        Map<String, Object> row = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            row.put((String) keyValues[i], keyValues[i + 1]);
        }
        return row;
    }
}
