package com.flowforge.analytics.dto;

public record StatusDistributionItemDto(
    String status,
    long count,
    double percentage
) {
}
