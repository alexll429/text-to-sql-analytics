package com.xule.text2sql.observability;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xule.text2sql.ask.AskResponse;
import com.xule.text2sql.ask.RunStats;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class ObservabilityTest {

    @Test
    void askMetricsRecordsStatusesLatencyAndTokens() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AskMetrics metrics = new AskMetrics(registry);
        AskResponse blocked = AskResponse.blocked("trace-1", "conv-1", "删掉订单", "DELETE FROM orders",
                "SQL_BLOCKED", "只允许 SELECT 只读查询，已拒绝执行。", new RunStats(1, 800, 40, 840), 12L);
        AskResponse ok = AskResponse.success("trace-2", "conv-1", "有效订单数", "SELECT COUNT(*) FROM orders",
                new com.xule.text2sql.query.QueryResult(java.util.List.of("cnt"),
                        java.util.List.of(java.util.Map.of("cnt", 21L)), false),
                new RunStats(2, 900, 50, 950), 100L);

        metrics.record(blocked);
        metrics.record(ok);

        assertThat(registry.get("text2sql.ask.requests").tag("status", "BLOCKED").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("text2sql.ask.requests").tag("status", "OK").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("text2sql.ask.errors").tag("errorCode", "SQL_BLOCKED").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("text2sql.ask.attempts").counter().count()).isEqualTo(3.0);
        assertThat(registry.get("text2sql.ask.tokens").tag("kind", "prompt").counter().count()).isEqualTo(1700.0);
        assertThat(registry.get("text2sql.ask.latency").timer().count()).isEqualTo(2L);
    }

    @Test
    void auditServiceWritesOneJsonLinePerRequestWithoutSecrets(@TempDir Path tempDir) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        Path auditFile = tempDir.resolve("logs").resolve("audit.jsonl");
        AuditService audit = new AuditService(mapper, auditFile.toString());
        AskResponse blocked = AskResponse.blocked("trace-audit-1", "conv-audit", "删掉订单", "DELETE FROM orders",
                "SQL_BLOCKED", "只允许 SELECT 只读查询，已拒绝执行。", new RunStats(1, 800, 40, 840), 12L);

        audit.record(blocked);

        assertThat(Files.readAllLines(auditFile)).hasSize(1);
        Map<?, ?> entry = mapper.readValue(Files.readString(auditFile), Map.class);
        assertThat(entry.get("traceId")).isEqualTo("trace-audit-1");
        assertThat(entry.get("status")).isEqualTo("BLOCKED");
        assertThat(entry.get("errorCode")).isEqualTo("SQL_BLOCKED");
        assertThat(entry.get("totalTokens")).isEqualTo(840);
        assertThat(entry.get("sql")).isEqualTo("DELETE FROM orders");
        assertThat(entry.containsKey("apiKey")).isFalse();
        assertThat(entry.containsKey("password")).isFalse();
        assertThat(entry.containsKey("prompt")).isFalse();
    }
}
