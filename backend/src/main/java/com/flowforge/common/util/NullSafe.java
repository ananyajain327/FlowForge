package com.flowforge.common.util;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.lang.NonNull;

import java.util.UUID;

/**
 * Flow-checked null-safety helpers for Spring @NonNull APIs under strict IDE static null analysis.
 */
public final class NullSafe {

    private NullSafe() {
    }

    public static @NonNull UUID uuid(UUID value) {
        if (value == null) {
            throw new IllegalArgumentException("Expected non-null UUID");
        }
        return value;
    }

    public static @NonNull Pageable pageable(Pageable value) {
        if (value == null) {
            throw new IllegalArgumentException("Expected non-null Pageable");
        }
        return value;
    }

    public static @NonNull Sort.Direction direction(Sort.Direction value) {
        if (value == null) {
            throw new IllegalArgumentException("Expected non-null Sort.Direction");
        }
        return value;
    }

    public static @NonNull String text(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Expected non-null String");
        }
        return value;
    }

    public static @NonNull <T> T entity(T value) {
        if (value == null) {
            throw new IllegalArgumentException("Expected non-null entity");
        }
        return value;
    }

    public static void publish(ApplicationEventPublisher publisher, Object event) {
        if (publisher != null && event != null) {
            publisher.publishEvent(event);
        }
    }
}
