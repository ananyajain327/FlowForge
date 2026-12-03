package com.flowforge.security;

import com.flowforge.common.exception.RateLimitExceededException;
import lombok.Getter;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory sliding-window rate limiter for sensitive authentication and invitation endpoints.
 */
@Component
public class AuthRateLimiter {

    private final ConcurrentHashMap<String, Deque<Instant>> windows = new ConcurrentHashMap<>();

    @Getter
    @Setter
    @Value("${flowforge.auth.rate-limit-per-minute:20}")
    private int maxAttemptsPerMinute;

    public void checkAndAcquire(String action, String clientIp, String identifier) {
        if (maxAttemptsPerMinute <= 0) {
            return;
        }
        String safeIp = clientIp == null || clientIp.isBlank() ? "unknown" : clientIp.trim();
        String safeId = identifier == null || identifier.isBlank() ? "anon" : identifier.trim().toLowerCase();
        String key = action + ":" + safeIp + ":" + safeId;

        Instant cutoff = Instant.now().minusSeconds(60);
        if (windows.size() > 1000) {
            windows.entrySet().removeIf(e -> {
                Deque<Instant> q = e.getValue();
                synchronized (q) {
                    while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) {
                        q.pollFirst();
                    }
                    return q.isEmpty();
                }
            });
        }
        Deque<Instant> timestamps = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxAttemptsPerMinute) {
                throw new RateLimitExceededException(
                    "Too many attempts. Please wait a minute before trying again."
                );
            }
            timestamps.addLast(Instant.now());
        }
    }

    public void clearAll() {
        windows.clear();
    }
}
