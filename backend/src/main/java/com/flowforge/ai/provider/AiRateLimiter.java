package com.flowforge.ai.provider;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded in-memory sliding-window rate limiter per (organizationId, userId).
 *
 * <p>Single-instance fallback only: state is local JVM memory and not shared across replicas.</p>
 */
@Component
public class AiRateLimiter {

    static final int MAX_TRACKED_KEYS = 10_000;
    private static final long WINDOW_SECONDS = 60L;

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;
    private final AtomicLong cleanupCounter = new AtomicLong();
    private final int maxKeys;

    public AiRateLimiter() {
        this(MAX_TRACKED_KEYS, Clock.systemUTC());
    }

    public AiRateLimiter(int maxKeys, Clock clock) {
        this.maxKeys = Math.max(100, maxKeys);
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public void checkAndAcquire(UUID orgId, UUID userId, int limitPerMinute) {
        int effectiveLimit = validateLimit(limitPerMinute);
        if (effectiveLimit <= 0) {
            return;
        }
        String key = safe(orgId) + ":" + safe(userId);
        Instant now = clock.instant();
        Instant cutoff = now.minusSeconds(WINDOW_SECONDS);
        maybeCleanup(cutoff);

        Window window = windows.computeIfAbsent(key, k -> {
            enforceCapacity(cutoff);
            return new Window();
        });
        synchronized (window) {
            prune(window.timestamps, cutoff);
            if (window.timestamps.size() >= effectiveLimit) {
                long retryAfterSeconds = retryAfterSeconds(window.timestamps, now);
                throw new AiProviderException(
                    "AI Copilot rate limit exceeded. Please wait before trying again.",
                    false,
                    429,
                    retryAfterSeconds
                );
            }
            window.timestamps.addLast(now);
            window.lastSeen = now;
        }
    }

    private void maybeCleanup(Instant cutoff) {
        if (windows.size() < maxKeys && cleanupCounter.incrementAndGet() % 256 != 0) {
            return;
        }
        cleanupCounter.set(0);
        windows.entrySet().removeIf(entry -> {
            Window window = entry.getValue();
            synchronized (window) {
                prune(window.timestamps, cutoff);
                return window.timestamps.isEmpty() && window.lastSeen.isBefore(cutoff);
            }
        });
    }

    private void enforceCapacity(Instant cutoff) {
        if (windows.size() < maxKeys) {
            return;
        }
        windows.entrySet().removeIf(entry -> {
            Window window = entry.getValue();
            synchronized (window) {
                prune(window.timestamps, cutoff);
                return window.timestamps.isEmpty() && window.lastSeen.isBefore(cutoff);
            }
        });
        if (windows.size() < maxKeys) {
            return;
        }
        int toEvict = Math.max(1, windows.size() - maxKeys + 1);
        for (String key : windows.keySet()) {
            if (toEvict <= 0 || windows.size() < maxKeys) {
                break;
            }
            if (windows.remove(key) != null) {
                toEvict--;
            }
        }
    }

    private static void prune(Deque<Instant> timestamps, Instant cutoff) {
        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.pollFirst();
        }
    }

    private static long retryAfterSeconds(Deque<Instant> timestamps, Instant now) {
        Instant oldest = timestamps.peekFirst();
        if (oldest == null) {
            return 1L;
        }
        long seconds = WINDOW_SECONDS - (now.getEpochSecond() - oldest.getEpochSecond());
        return Math.max(1L, Math.min(WINDOW_SECONDS, seconds));
    }

    private static int validateLimit(int limit) {
        if (limit < 0 || limit > 10_000) {
            throw new IllegalArgumentException("AI rate limit per minute must be between 0 and 10000");
        }
        return limit;
    }

    private static String safe(UUID value) {
        return value == null ? "unknown" : value.toString();
    }

    public void clearAll() {
        windows.clear();
    }

    public int trackedKeyCount() {
        return windows.size();
    }

    private static final class Window {
        private final Deque<Instant> timestamps = new ArrayDeque<>();
        private volatile Instant lastSeen = Instant.EPOCH;
    }
}
