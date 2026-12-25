package com.xule.text2sql.eval;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.xule.text2sql.query.QueryResult;

/**
 * Compares query results by values, not by SQL text or column aliases.
 * Numbers are compared by numeric value (so 21, 21.0 and 21.00 are equal);
 * otherwise cells are compared by their string form.
 */
public final class ResultComparator {

    private ResultComparator() {
    }

    public static boolean matches(QueryResult gold, QueryResult actual, String compareMode) {
        if (gold == null || actual == null || compareMode == null) {
            return false;
        }
        if (gold.columns().size() != actual.columns().size()) {
            return false;
        }
        String mode = compareMode.toLowerCase();
        if ("scalar".equals(mode)) {
            return gold.columns().size() == 1
                    && actual.columns().size() == 1
                    && gold.rows().size() == 1
                    && actual.rows().size() == 1
                    && scalar(gold).equals(scalar(actual));
        }
        if (gold.rows().size() != actual.rows().size()) {
            return false;
        }
        List<List<String>> goldRows = canonicalRows(gold);
        List<List<String>> actualRows = canonicalRows(actual);
        if ("unordered".equals(mode)) {
            return sortedRowKeys(goldRows).equals(sortedRowKeys(actualRows));
        }
        if ("ordered".equals(mode)) {
            return goldRows.equals(actualRows);
        }
        return false;
    }

    public static List<List<String>> canonicalRows(QueryResult result) {
        List<List<String>> rows = new ArrayList<>(result.rows().size());
        for (Map<String, Object> row : result.rows()) {
            List<String> values = new ArrayList<>(result.columns().size());
            for (String column : result.columns()) {
                values.add(canonicalValue(row.get(column)));
            }
            rows.add(values);
        }
        return rows;
    }

    private static String scalar(QueryResult result) {
        return canonicalValue(result.rows().get(0).get(result.columns().get(0)));
    }

    private static List<String> sortedRowKeys(List<List<String>> rows) {
        List<String> keys = new ArrayList<>(rows.size());
        for (List<String> row : rows) {
            keys.add(String.join("\u001F", row));
        }
        keys.sort(String::compareTo);
        return keys;
    }

    private static String canonicalValue(Object value) {
        if (value == null) {
            return "<NULL>";
        }
        if (value instanceof Number number) {
            try {
                BigDecimal decimal = new BigDecimal(number.toString()).stripTrailingZeros();
                if (decimal.compareTo(BigDecimal.ZERO) == 0) {
                    return "0";
                }
                return decimal.toPlainString();
            } catch (NumberFormatException ignored) {
                return number.toString();
            }
        }
        return value.toString();
    }
}
