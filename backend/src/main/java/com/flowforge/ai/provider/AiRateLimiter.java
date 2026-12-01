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
        Deque<Instant> timestamps = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        Instant cutoff = Instant.now().minusSeconds(60);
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
