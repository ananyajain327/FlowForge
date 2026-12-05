package com.flowforge.security;

import com.flowforge.ai.provider.AiProviderException;
import com.flowforge.ai.provider.AiRateLimiter;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AiRateLimiterTest {

    @Test
    void enforcesPerOrgUserLimitAndExpires() {
        AuthRateLimiterTest.MutableClock clock = new AuthRateLimiterTest.MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        AiRateLimiter limiter = new AiRateLimiter(100, clock);
        UUID org = UUID.randomUUID();
        UUID user = UUID.randomUUID();

        limiter.checkAndAcquire(org, user, 2);
        limiter.checkAndAcquire(org, user, 2);
        AiProviderException ex = assertThrows(AiProviderException.class, () -> limiter.checkAndAcquire(org, user, 2));
        assertEquals(429, ex.getStatusCode());
        assertTrue(ex.getRetryAfterSeconds() >= 1);

        // different user in same org is isolated
        assertDoesNotThrow(() -> limiter.checkAndAcquire(org, UUID.randomUUID(), 2));

        clock.plusSeconds(61);
        assertDoesNotThrow(() -> limiter.checkAndAcquire(org, user, 2));
    }

    @Test
    void capacityIsBounded() {
        AuthRateLimiterTest.MutableClock clock = new AuthRateLimiterTest.MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        AiRateLimiter limiter = new AiRateLimiter(100, clock);
        for (int i = 0; i < 300; i++) {
            limiter.checkAndAcquire(UUID.randomUUID(), UUID.randomUUID(), 10);
        }
        assertTrue(limiter.trackedKeyCount() <= 100);
    }

    @Test
    void rejectsInvalidLimit() {
        AiRateLimiter limiter = new AiRateLimiter();
        assertThrows(IllegalArgumentException.class, () -> limiter.checkAndAcquire(UUID.randomUUID(), UUID.randomUUID(), -1));
    }
}
