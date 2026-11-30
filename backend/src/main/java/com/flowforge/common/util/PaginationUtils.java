package com.flowforge.common.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.lang.NonNull;

import java.util.Map;

/**
 * Builds bounded Pageable requests with allow-listed sort properties.
 */
public final class PaginationUtils {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private PaginationUtils() {
    }

    public static @NonNull Pageable buildPageable(
        int page,
        int size,
        String sortBy,
        String sortDir,
        Map<String, String> allowedSortFields,
        @NonNull String defaultSortField,
        @NonNull Sort.Direction defaultDirection
    ) {
        int safePage = Math.max(0, page);
        int safeSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);

        String resolvedSortField = NullSafe.nonNull(
            allowedSortFields.getOrDefault(sortBy == null ? "" : sortBy.trim(), defaultSortField)
        );
        Sort.Direction direction = "desc".equalsIgnoreCase(sortDir)
            ? Sort.Direction.DESC
            : ("asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : defaultDirection);

        return NullSafe.nonNull(
            PageRequest.of(safePage, safeSize, Sort.by(NullSafe.nonNull(direction), resolvedSortField))
        );
    }

    public static String normalizeSearch(String search) {
        if (search == null) {
            return null;
        }
        String trimmed = search.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
