package com.flowforge.security;

import com.flowforge.common.exception.RateLimitExceededException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded in-memory sliding-window rate limiter for sensitive auth/invitation endpoints.
 *
 * <p>Single-instance fallback only: state is local JVM memory and is NOT shared across replicas.
 * A distributed backend (e.g., Redis) is required for multi-instance enforcement.</p>
 */
@Slf4j
@Component
public class AuthRateLimiter {

    static final int MAX_TRACKED_KEYS = 10_000;
    private static final long WINDOW_SECONDS = 60L;
    private static final String UNKNOWN_IP = "unknown";

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;
    private final AtomicLong cleanupCounter = new AtomicLong();
    private final int maxKeys;
    private volatile int maxAttemptsPerMinute;

    @org.springframework.beans.factory.annotation.Autowired
    public AuthRateLimiter(@Value("${flowforge.auth.rate-limit-per-minute:10}") int maxAttemptsPerMinute) {
        this(maxAttemptsPerMinute, MAX_TRACKED_KEYS, Clock.systemUTC());
    }

    public AuthRateLimiter(int maxAttemptsPerMinute, int maxKeys, Clock clock) {
        this.maxAttemptsPerMinute = validateLimit(maxAttemptsPerMinute);
        this.maxKeys = Math.max(100, maxKeys);
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Enforces an IP bucket (primary) and a normalized identifier bucket (additional).
     * Different identifiers from the same IP cannot bypass the IP bucket.
     */
    public void checkAndAcquire(String action, String clientIp, String identifier) {
        int limit = this.maxAttemptsPerMinute;
        if (limit <= 0) {
            return;
        }
        String safeAction = normalizeAction(action);
        String safeIp = normalizeIp(clientIp);
        Instant now = clock.instant();
        Instant cutoff = now.minusSeconds(WINDOW_SECONDS);
        maybeCleanup(cutoff);

        // Primary: per-action + IP bucket.
        acquire("ip:" + safeAction + ":" + safeIp, limit, now, cutoff, safeAction, safeIp);

        // Additional: per-action + normalized identifier bucket (email/token owner), keyed by hash.
        String normalizedIdentifier = normalizeIdentifier(identifier);
        if (normalizedIdentifier != null) {
            String idHash = sha256Hex(normalizedIdentifier);
            acquire("id:" + safeAction + ":" + idHash, limit, now, cutoff, safeAction, safeIp);
        }
    }

    /**
     * Enforces a per-action + IP bucket only (used for invitation endpoints; never uses tokens).
     */
    public void checkAndAcquireIpOnly(String action, String clientIp) {
        int limit = this.maxAttemptsPerMinute;
        if (limit <= 0) {
            return;
        }
        String safeAction = normalizeAction(action);
        String safeIp = normalizeIp(clientIp);
        Instant now = clock.instant();
        Instant cutoff = now.minusSeconds(WINDOW_SECONDS);
        maybeCleanup(cutoff);
        acquire("ip:" + safeAction + ":" + safeIp, limit, now, cutoff, safeAction, safeIp);
    }

    private void acquire(String key, int limit, Instant now, Instant cutoff, String safeAction, String safeIp) {
        Window window = windows.computeIfAbsent(key, k -> {
            enforceCapacity(cutoff);
            return new Window();
        });
        synchronized (window) {
            prune(window.timestamps, cutoff);
            if (window.timestamps.size() >= limit) {
                long retryAfterSeconds = retryAfterSeconds(window.timestamps, now);
                log.warn("Rate limit exceeded action={} ip={} retryAfterSeconds={} bucket={}", safeAction, safeIp, retryAfterSeconds, bucketType(key));
                throw new RateLimitExceededException(
                    "Too many attempts. Please wait before trying again.",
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
            Window removed = windows.remove(key);
            if (removed != null) {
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
            throw new IllegalArgumentException("flowforge.auth.rate-limit-per-minute must be between 0 and 10000");
        }
        return limit;
    }

    private static String normalizeAction(String action) {
        if (action == null || action.isBlank()) {
            return "unknown-action";
        }
        return action.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeIp(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return UNKNOWN_IP;
        }
        return clientIp.trim();
    }

    private static String normalizeIdentifier(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return null;
        }
        String normalized = identifier.trim().toLowerCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String bucketType(String key) {
        return key.startsWith("id:") ? "identifier" : "ip";
    }

    public void clearAll() {
        windows.clear();
    }

    public int getMaxAttemptsPerMinute() {
        return maxAttemptsPerMinute;
    }

    /**
     * Test/support hook. Validates and updates the in-memory limit for the current instance only.
     */
    public void setMaxAttemptsPerMinute(int maxAttemptsPerMinute) {
        this.maxAttemptsPerMinute = validateLimit(maxAttemptsPerMinute);
    }

    public int getMaxTrackedKeys() {
        return maxKeys;
    }

    int trackedKeyCount() {
        return windows.size();
    }

    private static final class Window {
        private final Deque<Instant> timestamps = new ArrayDeque<>();
        private volatile Instant lastSeen = Instant.EPOCH;
    }
}
