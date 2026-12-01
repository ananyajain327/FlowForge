package com.flowforge.analytics.service;

import java.util.Set;
import java.util.UUID;

public record AnalyticsScope(
    UUID organizationId,
    UUID currentUserId,
    boolean admin,
    boolean manager,
    boolean approver,
    boolean requesterOnly,
    Set<UUID> allowedDepartmentIds,
    UUID forcedRequesterId,
    UUID forcedApproverId
) {
}
