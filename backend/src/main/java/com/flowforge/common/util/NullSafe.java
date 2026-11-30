package com.flowforge.common.util;

import org.springframework.lang.NonNull;

import java.util.Objects;

/**
 * Null-safety bridge for Spring @NonNull APIs under strict IDE static null analysis.
 */
public final class NullSafe {

    private NullSafe() {
    }

    @SuppressWarnings("null")
    public static <T> @NonNull T nonNull(T value) {
        return Objects.requireNonNull(value, "Expected non-null value");
    }
}
