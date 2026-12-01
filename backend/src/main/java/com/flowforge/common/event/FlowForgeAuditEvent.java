package com.flowforge.common.event;

import com.flowforge.audit.AuditOutcome;
import lombok.Builder;
import lombok.Getter;

import java.util.UUID;

/**
 * Loosely coupled application event published by domain modules to append
 * tamper-resistant entries to the centralized audit trail.
 */
@Getter
@Builder
public class FlowForgeAuditEvent {

    private final UUID organizationId;
    private final UUID actorUserId;
    private final String actorName;
    private final String actorRole;
    private final UUID departmentId;
    private final String departmentName;
    private final String action;
    private final String entityType;
    private final String entityId;
    private final String entityDisplay;
    private final AuditOutcome outcome;
    private final String reason;
    private final String ipAddress;
    private final String correlationId;
    private final String previousState;
    private final String newState;
    private final String metadata;
}
