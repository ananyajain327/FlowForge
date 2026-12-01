package com.flowforge.audit.dto;

import java.util.List;

public record AuditStatisticsResponse(
    long totalEvents,
    long eventsToday,
    long failedEvents,
    long deniedEvents,
    List<AuditLogResponse> recentEvents
) {
}
