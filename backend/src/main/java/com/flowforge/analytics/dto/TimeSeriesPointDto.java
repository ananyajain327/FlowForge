package com.flowforge.analytics.dto;

public record TimeSeriesPointDto(
    String bucket,
    long submitted,
    long completed,
    long rejected,
    long cancelled
) {
}
