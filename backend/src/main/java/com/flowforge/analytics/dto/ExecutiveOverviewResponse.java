package com.flowforge.analytics.dto;

import java.time.Instant;
import java.util.List;

public record ExecutiveOverviewResponse(
    Instant startDate,
    Instant endDate,
    String timezone,
    List<KpiMetricDto> kpis
) {
}
