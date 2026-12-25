package com.xule.text2sql.observability;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xule.text2sql.ask.AskResponse;

/**
 * Append-only local audit trail (one JSON object per line). It intentionally
 * records the request outcome, generated SQL, status, latency and token usage
 * but never API keys, database passwords or prompts. A write failure must not
 * break the user-facing query, so it is logged and swallowed.
 */
@Component
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final ObjectMapper objectMapper;
    private final Path auditFile;

    public AuditService(ObjectMapper objectMapper,
                        @Value("${observability.audit-file:logs/audit.jsonl}") String auditFile) {
        this.objectMapper = objectMapper;
        this.auditFile = Path.of(auditFile).toAbsolutePath().normalize();
    }

    public synchronized void record(AskResponse response) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("timestamp", Instant.now().toString());
        entry.put("traceId", response.traceId());
        entry.put("conversationId", response.conversationId());
        entry.put("question", response.question());
        entry.put("status", response.status());
        entry.put("sql", response.sql());
        entry.put("rowCount", response.rowCount());
        entry.put("truncated", response.truncated());
        entry.put("errorCode", response.errorCode());
        entry.put("message", response.message());
        entry.put("attempts", response.attempts());
        entry.put("promptTokens", response.promptTokens());
        entry.put("completionTokens", response.completionTokens());
        entry.put("totalTokens", response.totalTokens());
        entry.put("latencyMs", response.latencyMs());
        try {
            Path parent = auditFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String line = objectMapper.writeValueAsString(entry);
            Files.writeString(auditFile, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            log.warn("audit write failed traceId={} file={} error={}",
                    response.traceId(), auditFile, e.getMessage());
        }
    }
}
