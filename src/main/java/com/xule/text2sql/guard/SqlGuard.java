package com.xule.text2sql.guard;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.xule.text2sql.config.Text2SqlProperties;

import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.util.TablesNamesFinder;

/**
 * M2 safety gate. A SQL string is parsed as an AST, checked as a single
 * read-only SELECT on whitelisted tables, and finally wrapped with a hard
 * outer LIMIT. Anything it does not positively understand is blocked.
 *
 * The read-only database account is the second, independent line of defense.
 */
@Component
public class SqlGuard {

    private static final List<Pattern> DANGEROUS_PATTERNS = List.of(
            Pattern.compile("(?i)\\b(sleep|benchmark|load_file|get_lock|release_lock)\\s*\\("),
            Pattern.compile("(?i)\\binto\\s+(outfile|dumpfile)\\b"),
            Pattern.compile("(?i)\\binto\\s+@"),
            Pattern.compile("(?i)\\bfor\\s+(update|share)\\b"),
            Pattern.compile("(?i)\\block\\s+in\\s+share\\s+mode\\b"),
            Pattern.compile("(?i)\\b(information_schema|performance_schema|mysql|sys)\\s*\\.")
    );

    private final Text2SqlProperties properties;

    public SqlGuard(Text2SqlProperties properties) {
        this.properties = properties;
    }

    public GuardResult validate(String rawSql) {
        if (rawSql == null || rawSql.isBlank()) {
            return GuardResult.block("SQL_BLOCKED", "SQL 为空，已拒绝执行。");
        }
        String sql = rawSql.trim();
        while (sql.endsWith(";")) {
            sql = sql.substring(0, sql.length() - 1).trim();
        }
        if (sql.isEmpty()) {
            return GuardResult.block("SQL_BLOCKED", "SQL 为空，已拒绝执行。");
        }
        if (sql.length() > properties.getMaxSqlLength()) {
            return GuardResult.block("SQL_BLOCKED", "SQL 过长，超过安全上限。");
        }
        if (sql.contains(";")) {
            return GuardResult.block("SQL_BLOCKED", "只允许单条 SQL，已拒绝执行。");
        }
        for (Pattern pattern : DANGEROUS_PATTERNS) {
            if (pattern.matcher(sql).find()) {
                return GuardResult.block("SQL_BLOCKED", "SQL 包含不允许的语法或函数，已拒绝执行。");
            }
        }

        try {
            Statements statements = CCJSqlParserUtil.parseStatements(sql);
            if (statements.size() != 1) {
                return GuardResult.block("SQL_BLOCKED", "只允许单条 SQL，已拒绝执行。");
            }
            Statement statement = statements.get(0);
            if (!(statement instanceof Select)) {
                return GuardResult.block("SQL_BLOCKED", "只允许 SELECT 只读查询，已拒绝执行。");
            }

            Set<String> tables = new TablesNamesFinder<Void>().getTables(statement);
            if (tables != null) {
                String allowedSchema = properties.getAllowedSchema().toLowerCase(Locale.ROOT);
                Set<String> allowedTables = properties.getAllowedTables().stream()
                        .map(t -> t.toLowerCase(Locale.ROOT))
                        .collect(Collectors.toSet());
                for (String rawTable : tables) {
                    String cleaned = rawTable.replace("`", "").replace("\"", "").trim().toLowerCase(Locale.ROOT);
                    String[] parts = cleaned.split("\\.");
                    if (parts.length > 2) {
                        return GuardResult.block("SQL_BLOCKED", "不允许访问表：" + rawTable);
                    }
                    if (parts.length == 2 && !allowedSchema.equals(parts[0])) {
                        return GuardResult.block("SQL_BLOCKED", "不允许访问 schema：" + parts[0]);
                    }
                    String table = parts[parts.length - 1];
                    if (!allowedTables.contains(table)) {
                        return GuardResult.block("SQL_BLOCKED", "不允许访问表：" + table);
                    }
                }
            }
        } catch (JSQLParserException e) {
            return GuardResult.block("SQL_BLOCKED", "SQL 无法解析，已拒绝执行。");
        }

        long requestedLimit = (long) properties.getMaxRows() + 1L;
        String limitedSql = "SELECT * FROM (" + sql + ") AS _text2sql_guard LIMIT " + requestedLimit;
        return GuardResult.allow(limitedSql);
    }
}
