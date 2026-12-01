package com.flowforge.analytics.dto;

import com.flowforge.request.RequestStatus;
import com.flowforge.sla.SlaStatus;
import com.flowforge.task.TaskPriority;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

public record AnalyticsFilter(
    Instant startDate,
    Instant endDate,
    UUID departmentId,
    UUID workflowId,
    RequestStatus requestStatus,
    TaskPriority priority,
    SlaStatus slaStatus,
    UUID approverId,
    UUID requesterId,
    String groupBy,
    List<UUID> workflowIds
) {
    public static AnalyticsFilter normalize(
        Instant startDate,
        Instant endDate,
        UUID departmentId,
        UUID workflowId,
        RequestStatus requestStatus,
        TaskPriority priority,
        SlaStatus slaStatus,
        UUID approverId,
        UUID requesterId,
        String groupBy,
        List<UUID> workflowIds
    ) {
        Instant resolvedEnd = endDate != null ? endDate : Instant.now();
        Instant resolvedStart = startDate != null ? startDate : resolvedEnd.minus(30, ChronoUnit.DAYS);
        if (resolvedStart.isAfter(resolvedEnd)) {
            Instant tmp = resolvedStart;
            resolvedStart = resolvedEnd;
            resolvedEnd = tmp;
        }
        String resolvedGroupBy = (groupBy == null || groupBy.isBlank()) ? "DAY" : groupBy.trim().toUpperCase();
        if (!resolvedGroupBy.equals("DAY") && !resolvedGroupBy.equals("WEEK") && !resolvedGroupBy.equals("MONTH")) {
            resolvedGroupBy = "DAY";
        }
        return new AnalyticsFilter(
            resolvedStart,
            resolvedEnd,
            departmentId,
            workflowId,
            requestStatus,
            priority,
            slaStatus,
            approverId,
            requesterId,
            resolvedGroupBy,
            workflowIds
        );
    }

    public Instant previousStartDate() {
        long seconds = Math.max(1L, Duration.between(startDate, endDate).getSeconds());
        return startDate.minusSeconds(seconds);
    }

    public Instant previousEndDate() {
        return startDate;
    }
}
