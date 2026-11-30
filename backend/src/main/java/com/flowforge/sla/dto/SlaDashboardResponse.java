package com.flowforge.sla.dto;

import java.util.List;

public record SlaDashboardResponse(
    long totalActive,
    long warningCount,
    long overdueCount,
    long pausedCount,
    long completedWithinSla,
    long breachedSla,
    double complianceRatePercent,
    double averageCompletionMinutes,
    long totalEscalations,
    long escalationsToday,
    List<SlaBreakdownItem> byDepartment,
    List<SlaBreakdownItem> byWorkflow
) {}
