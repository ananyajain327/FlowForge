package com.flowforge.security;

import com.flowforge.common.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class AuthRateLimiterTest {

    @Test
    void slidingWindowExpiresOldAttempts() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(2, 100, clock);

        limiter.checkAndAcquire("login", "10.0.0.1", "user@example.com");
        limiter.checkAndAcquire("login", "10.0.0.1", "user@example.com");
        RateLimitExceededException ex = assertThrows(RateLimitExceededException.class,
            () -> limiter.checkAndAcquire("login", "10.0.0.1", "user@example.com"));
        assertTrue(ex.getRetryAfterSeconds() >= 1 && ex.getRetryAfterSeconds() <= 60);

        clock.plusSeconds(61);
        assertDoesNotThrow(() -> limiter.checkAndAcquire("login", "10.0.0.1", "user@example.com"));
    }

    @Test
    void ipBucketBlocksDifferentEmailsFromSameIp() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(2, 100, clock);

        limiter.checkAndAcquire("login", "203.0.113.10", "a@example.com");
        limiter.checkAndAcquire("login", "203.0.113.10", "b@example.com");
        assertThrows(RateLimitExceededException.class,
            () -> limiter.checkAndAcquire("login", "203.0.113.10", "c@example.com"));
    }

    @Test
    void identifierBucketBlocksSameEmailAcrossIps() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(2, 100, clock);

        limiter.checkAndAcquire("login-email", "198.51.100.1", "User@Example.com");
        limiter.checkAndAcquire("login-email", "198.51.100.2", " user@example.com ");
        assertThrows(RateLimitExceededException.class,
            () -> limiter.checkAndAcquire("login-email", "198.51.100.3", "USER@EXAMPLE.COM"));
    }

    @Test
    void ipOnlyModeDoesNotUseIdentifier() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(2, 100, clock);

        limiter.checkAndAcquireIpOnly("invitation-accept", "203.0.113.9");
        limiter.checkAndAcquireIpOnly("invitation-accept", "203.0.113.9");
        assertThrows(RateLimitExceededException.class,
            () -> limiter.checkAndAcquireIpOnly("invitation-accept", "203.0.113.9"));

        // Different IP still allowed.
        assertDoesNotThrow(() -> limiter.checkAndAcquireIpOnly("invitation-accept", "203.0.113.10"));
    }

    @Test
    void capacityIsBounded() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(10, 100, clock);
        for (int i = 0; i < 300; i++) {
            limiter.checkAndAcquireIpOnly("login", "10.0.0." + i);
        }
        assertTrue(limiter.trackedKeyCount() <= 100);
        assertTrue(limiter.trackedKeyCount() > 0);
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new AuthRateLimiter(-1, 100, Clock.systemUTC()));
        assertThrows(IllegalArgumentException.class, () -> new AuthRateLimiter(10001, 100, Clock.systemUTC()));
    }

    static final class MutableClock extends Clock {
        private Instant current;
        MutableClock(Instant current) { this.current = current; }
        void plusSeconds(long seconds) { this.current = this.current.plusSeconds(seconds); }
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return current; }
    }
}
