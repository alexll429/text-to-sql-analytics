package com.xule.text2sql.schema;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.xule.text2sql.config.Text2SqlProperties;

/**
 * Reads the whitelisted table metadata from information_schema and turns it
 * into a compact, LLM-friendly schema description.
 */
@Service
public class SchemaService {

    private static final String COLUMNS_SQL = """
            SELECT table_name, column_name, column_type, column_key
            FROM information_schema.columns
            WHERE LOWER(table_schema) = LOWER(?)
            ORDER BY table_name, ordinal_position
            """;

    private final JdbcTemplate jdbcTemplate;
    private final Text2SqlProperties properties;

    public SchemaService(JdbcTemplate jdbcTemplate, Text2SqlProperties properties) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
    }

    public String describeSchema() {
        Set<String> allowedTables = properties.getAllowedTables().stream()
                .map(t -> t.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        List<ColumnRow> rows = jdbcTemplate.query(COLUMNS_SQL,
                (rs, rowNum) -> new ColumnRow(
                        rs.getString("table_name"),
                        rs.getString("column_name"),
                        rs.getString("column_type"),
                        rs.getString("column_key")),
                properties.getAllowedSchema());

        Map<String, List<ColumnRow>> grouped = new LinkedHashMap<>();
        for (ColumnRow row : rows) {
            String normalizedTable = row.table().toLowerCase(Locale.ROOT);
            if (!allowedTables.contains(normalizedTable)) {
                continue;
            }
            grouped.computeIfAbsent(row.table(), ignored -> new java.util.ArrayList<>()).add(row);
        }
        if (grouped.isEmpty()) {
            throw new IllegalStateException(
                    "未在 schema " + properties.getAllowedSchema() + " 找到白名单表，请确认数据库已初始化。");
        }

        StringBuilder result = new StringBuilder();
        grouped.forEach((table, columns) -> {
            result.append(table).append("(");
            for (int i = 0; i < columns.size(); i++) {
                ColumnRow column = columns.get(i);
                if (i > 0) {
                    result.append(", ");
                }
                result.append(column.name()).append(" ").append(column.type());
                if ("PRI".equalsIgnoreCase(column.key())) {
                    result.append(" PK");
                }
            }
            result.append(")\n");
        });
        return result.toString().strip();
    }

    private record ColumnRow(String table, String name, String type, String key) {
    }
}
