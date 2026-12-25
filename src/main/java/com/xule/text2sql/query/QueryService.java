package com.xule.text2sql.query;

import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.xule.text2sql.config.Text2SqlProperties;

/**
 * Executes already validated SQL via the read-only MySQL account.
 * The outer LIMIT from SqlGuard allows detecting truncation without loading an
 * unbounded result set into memory.
 */
@Service
public class QueryService {

    private final JdbcTemplate jdbcTemplate;
    private final int maxRows;

    public QueryService(JdbcTemplate jdbcTemplate, Text2SqlProperties properties) {
        this.jdbcTemplate = jdbcTemplate;
        this.maxRows = properties.getMaxRows();
        this.jdbcTemplate.setQueryTimeout(properties.getQueryTimeoutSeconds());
        this.jdbcTemplate.setMaxRows(maxRows + 1);
    }

    public QueryResult execute(String guardedSql) {
        return jdbcTemplate.query(guardedSql, rs -> {
            ResultSetMetaData meta = rs.getMetaData();
            int count = meta.getColumnCount();
            List<String> columns = new ArrayList<>(count);
            for (int i = 1; i <= count; i++) {
                columns.add(meta.getColumnLabel(i));
            }

            List<Map<String, Object>> rows = new ArrayList<>();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= count; i++) {
                    row.put(columns.get(i - 1), rs.getObject(i));
                }
                rows.add(row);
            }

            boolean truncated = rows.size() > maxRows;
            if (truncated) {
                rows = new ArrayList<>(rows.subList(0, maxRows));
            }
            return new QueryResult(columns, rows, truncated);
        });
    }
}
