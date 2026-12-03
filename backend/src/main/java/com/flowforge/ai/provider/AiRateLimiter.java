package com.flowforge.ai.provider;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory sliding-window rate limiter per (organizationId, userId).
 */
@Component
public class AiRateLimiter {

    private final ConcurrentHashMap<String, Deque<Instant>> windows = new ConcurrentHashMap<>();

    public void checkAndAcquire(UUID orgId, UUID userId, int limitPerMinute) {
        if (limitPerMinute <= 0) {
            return;
        }
        String key = orgId + ":" + userId;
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
            if (timestamps.size() >= limitPerMinute) {
                throw new AiProviderException(
                    "AI Copilot rate limit exceeded (" + limitPerMinute + " requests/minute). Please wait briefly.",
                    false,
                    429
                );
            }
            timestamps.addLast(Instant.now());
        }
    }
}
