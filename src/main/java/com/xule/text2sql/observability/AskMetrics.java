package com.xule.text2sql.observability;

import java.time.Duration;

import org.springframework.stereotype.Component;

import com.xule.text2sql.ask.AskResponse;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * Micrometer metrics exposed through Actuator /actuator/metrics.
 * Only aggregate counters/timers are recorded; no question text or SQL is
 * placed in metric tags (to keep cardinality and sensitive content bounded).
 */
@Component
public class AskMetrics {

    private final MeterRegistry registry;

    public AskMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void record(AskResponse response) {
        String status = response.status() == null ? "UNKNOWN" : response.status();
        registry.counter("text2sql.ask.requests", "status", status).increment();
        if (response.errorCode() != null) {
            registry.counter("text2sql.ask.errors", "errorCode", response.errorCode()).increment();
        }
        if (response.latencyMs() != null) {
            registry.timer("text2sql.ask.latency").record(Duration.ofMillis(response.latencyMs()));
        }
        if (response.attempts() != null) {
            registry.counter("text2sql.ask.attempts").increment(response.attempts());
        }
        if (response.promptTokens() != null) {
            registry.counter("text2sql.ask.tokens", "kind", "prompt").increment(response.promptTokens());
        }
        if (response.completionTokens() != null) {
            registry.counter("text2sql.ask.tokens", "kind", "completion")
                    .increment(response.completionTokens());
        }
        if (response.totalTokens() != null) {
            registry.counter("text2sql.ask.tokens", "kind", "total").increment(response.totalTokens());
        }
        if (Boolean.TRUE.equals(response.truncated())) {
            registry.counter("text2sql.ask.truncated").increment();
        }
    }
}
