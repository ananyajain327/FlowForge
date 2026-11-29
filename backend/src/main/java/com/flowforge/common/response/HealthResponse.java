package com.flowforge.common.response;

import java.time.Instant;

public record HealthResponse(
    String status,
    String application,
    String databaseStatus,
    String databaseProduct,
    Instant timestamp
) {
}
