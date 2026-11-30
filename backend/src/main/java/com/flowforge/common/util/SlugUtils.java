package com.flowforge.common.util;

import java.util.Locale;

/**
 * Utility helpers for generating and normalizing URL-safe organization slugs and department codes.
 */
public final class SlugUtils {

    private SlugUtils() {
    }

    public static String normalizeSlug(String rawSlug) {
        if (rawSlug == null) {
            return null;
        }
        String trimmed = rawSlug.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String toSlugBase(String input, String fallback, int maxLength) {
        String base = input == null
            ? ""
            : input.trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (base.isEmpty()) {
            base = fallback;
        }
        if (base.length() > maxLength) {
            base = base.substring(0, maxLength).replaceAll("-+$", "");
            if (base.isEmpty()) {
                base = fallback;
            }
        }
        return base;
    }

    public static String toCodeBase(String input, String fallback, int maxLength) {
        String base = input == null
            ? ""
            : input.trim()
                .toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (base.isEmpty()) {
            base = fallback;
        }
        if (base.length() > maxLength) {
            base = base.substring(0, maxLength).replaceAll("_+$", "");
            if (base.isEmpty()) {
                base = fallback;
            }
        }
        return base;
    }
}
