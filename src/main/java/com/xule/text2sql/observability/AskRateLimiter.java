package com.xule.text2sql.observability;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Small, dependency-free per-client sliding-window limiter for POST /api/ask.
 * It is a local-demo safeguard, not a distributed/production rate limiter.
 * State is in process memory and is reset on restart.
 */
@Component
public class AskRateLimiter {

    private final int maxRequests;
    private final long windowNanos;
    private final Map<String, Deque<Long>> requestsByClient = new ConcurrentHashMap<>();

    public AskRateLimiter(
            @Value("${observability.rate-limit.max-requests:30}") int maxRequests,
            @Value("${observability.rate-limit.window-seconds:60}") long windowSeconds) {
        this.maxRequests = Math.max(1, maxRequests);
        this.windowNanos = TimeUnit.SECONDS.toNanos(Math.max(1, windowSeconds));
    }

    public boolean tryAcquire(String clientKey) {
        long now = System.nanoTime();
        String key = clientKey == null || clientKey.isBlank() ? "unknown" : clientKey;
        Deque<Long> requests = requestsByClient.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (requests) {
            evictExpired(requests, now);
            if (requests.size() >= maxRequests) {
                return false;
            }
            requests.addLast(now);
            return true;
        }
    }

    public long windowSeconds() {
        return Math.max(1, TimeUnit.NANOSECONDS.toSeconds(windowNanos));
    }

    public int maxRequests() {
        return maxRequests;
    }

    private void evictExpired(Deque<Long> requests, long now) {
        while (!requests.isEmpty() && now - requests.peekFirst() >= windowNanos) {
            requests.removeFirst();
        }
    }
}
