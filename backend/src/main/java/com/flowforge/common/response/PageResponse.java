package com.flowforge.common.response;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Standard paginated list wrapper used across list endpoints.
 */
public record PageResponse<T>(
    List<T> items,
    int page,
    int size,
    long totalElements,
    int totalPages,
    boolean first,
    boolean last
) {
    public static <T> PageResponse<T> from(Page<T> pageData) {
        return new PageResponse<>(
            pageData.getContent(),
            pageData.getNumber(),
            pageData.getSize(),
            pageData.getTotalElements(),
            pageData.getTotalPages(),
            pageData.isFirst(),
            pageData.isLast()
        );
    }
}
