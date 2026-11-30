package com.flowforge.common.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Map;

/**
 * Builds bounded Pageable requests with allow-listed sort properties.
 */
public final class PaginationUtils {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private PaginationUtils() {
    }

    public static Pageable buildPageable(
        int page,
        int size,
        String sortBy,
        String sortDir,
        Map<String, String> allowedSortFields,
        String defaultSortField,
        Sort.Direction defaultDirection
    ) {
        int safePage = Math.max(0, page);
        int safeSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);

        String resolvedSortField = allowedSortFields.getOrDefault(
            sortBy == null ? "" : sortBy.trim(),
            defaultSortField
        );
        Sort.Direction direction = "desc".equalsIgnoreCase(sortDir)
            ? Sort.Direction.DESC
            : ("asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : defaultDirection);

        return PageRequest.of(safePage, safeSize, Sort.by(direction, resolvedSortField));
    }

    public static String normalizeSearch(String search) {
        if (search == null) {
            return null;
        }
        String trimmed = search.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
