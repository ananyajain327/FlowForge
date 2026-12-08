package com.flowforge.notification;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationOutboxRetryPolicyTest {

    @Test
    void usesNonZeroExponentialBackoffCappedAtMax() {
        NotificationOutboxProperties properties = new NotificationOutboxProperties();
        properties.setRetryDelaySeconds(2L);
        properties.setRetryMaxDelaySeconds(8L);
        NotificationOutboxRetryPolicy policy = new NotificationOutboxRetryPolicy(properties);
        Instant now = Instant.parse("2026-12-07T12:00:00Z");

        assertThat(policy.nextRetryAt(1, now)).isEqualTo(now.plusSeconds(2));
        assertThat(policy.nextRetryAt(2, now)).isEqualTo(now.plusSeconds(4));
        assertThat(policy.nextRetryAt(3, now)).isEqualTo(now.plusSeconds(8));
        assertThat(policy.nextRetryAt(4, now)).isEqualTo(now.plusSeconds(8));
    }

    @Test
    void treatsRetryLimitAsPermanent() {
        NotificationOutboxProperties properties = new NotificationOutboxProperties();
        NotificationOutboxRetryPolicy policy = new NotificationOutboxRetryPolicy(properties);

        assertThat(policy.isPermanent(2, 3)).isFalse();
        assertThat(policy.isPermanent(3, 3)).isTrue();
        assertThat(policy.isPermanent(1, 0)).isTrue();
    }
}
