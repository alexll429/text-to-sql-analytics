package com.xule.text2sql.observability;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Applies the local rate limiter only to POST /api/ask. The client key is the
 * socket remote address (no X-Forwarded-For trust, to avoid trivial spoofing
 * in a direct-exposure demo).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class AskRateLimitFilter extends OncePerRequestFilter {

    private final AskRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;

    public AskRateLimitFilter(AskRateLimiter rateLimiter, ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !("POST".equalsIgnoreCase(request.getMethod()) && "/api/ask".equals(request.getRequestURI()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!rateLimiter.tryAcquire(request.getRemoteAddr())) {
            response.setStatus(429);
            response.setContentType("application/json;charset=UTF-8");
            response.setHeader("Retry-After", String.valueOf(rateLimiter.windowSeconds()));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("timestamp", Instant.now().toString());
            body.put("status", "ERROR");
            body.put("errorCode", "RATE_LIMITED");
            body.put("message", "请求过于频繁，请稍后再试。");
            body.put("latencyMs", 0);
            objectMapper.writeValue(response.getWriter(), body);
            return;
        }
        filterChain.doFilter(request, response);
    }
}
