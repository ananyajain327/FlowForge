package com.flowforge.analytics.dto;

public record ApprovalTrendPointDto(
    String bucket,
    long approved,
    long rejected,
    long sentBack
) {
}
