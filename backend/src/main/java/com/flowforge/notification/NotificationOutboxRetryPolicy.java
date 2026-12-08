package com.flowforge.notification;

import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class NotificationOutboxRetryPolicy {

    private final NotificationOutboxProperties properties;

    public NotificationOutboxRetryPolicy(NotificationOutboxProperties properties) {
        this.properties = properties;
    }

    public boolean isPermanent(int nextRetryCount, int maxRetries) {
        return nextRetryCount >= Math.max(1, maxRetries);
    }

    public Instant nextRetryAt(int nextRetryCount, Instant now) {
        long base = Math.max(0L, properties.getRetryDelaySeconds());
        long max = Math.max(base, properties.getRetryMaxDelaySeconds());
        if (base == 0L) {
            return now;
        }
        long delay = base;
        for (int i = 1; i < nextRetryCount && delay < max; i++) {
            if (delay > max / 2) {
                delay = max;
                break;
            }
            delay *= 2;
        }
        return now.plusSeconds(Math.min(delay, max));
    }
}
