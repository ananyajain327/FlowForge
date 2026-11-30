package com.flowforge.sla.dto;

public record SlaBreakdownItem(
    String label,
    long totalCount,
    long withinSlaCount,
    long breachedOrOverdueCount
) {}
