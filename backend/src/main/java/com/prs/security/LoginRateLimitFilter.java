package com.prs.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fixed-sliding-window IP rate limiter protecting authentication endpoints
 * (/api/auth/login and /api/auth/password-reset/request) from brute-force attacks.
 */
@Component
public class LoginRateLimitFilter extends OncePerRequestFilter {

    private final Map<String, Deque<Long>> requestWindows = new ConcurrentHashMap<>();

    @Value("${app.security.login-rate-limit-max-attempts:10}")
    private int maxAttempts;

    @Value("${app.security.login-rate-limit-window-seconds:60}")
    private long windowSeconds;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        if (!isRateLimitedEndpoint(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientKey = resolveClientIp(request) + ":" + request.getRequestURI();
        long nowMs = System.currentTimeMillis();
        long windowMs = Math.max(1L, windowSeconds) * 1000L;

        Deque<Long> timestamps = requestWindows.computeIfAbsent(clientKey, k -> new ArrayDeque<>());
        boolean allowed;
        long retryAfterSeconds = Math.max(1L, windowSeconds);

        synchronized (timestamps) {
            long cutoff = nowMs - windowMs;
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= Math.max(1, maxAttempts)) {
                allowed = false;
                long oldest = timestamps.peekFirst() != null ? timestamps.peekFirst() : nowMs;
                retryAfterSeconds = Math.max(1L, (oldest + windowMs - nowMs + 999L) / 1000L);
            } else {
                timestamps.addLast(nowMs);
                allowed = true;
            }
        }

        // Prevent unbounded map growth under heavy DDoS traffic
        if (requestWindows.size() > 10_000) {
            requestWindows.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    return entry.getValue().isEmpty() || entry.getValue().peekLast() < nowMs - windowMs;
                }
            });
        }

        if (!allowed) {
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(
                    "{\"status\":429,\"error\":\"Too Many Requests\",\"message\":\"Too many authentication attempts. Please retry later.\"}"
            );
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isRateLimitedEndpoint(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String path = request.getRequestURI();
        return "/api/auth/login".equals(path) || "/api/auth/password-reset/request".equals(path);
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }

    public void resetBuckets() {
        requestWindows.clear();
    }
}
