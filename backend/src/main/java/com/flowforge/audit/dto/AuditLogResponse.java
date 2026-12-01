package com.flowforge.audit.dto;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.audit.entity.AuditLog;

import java.time.Instant;
import java.util.UUID;

public record AuditLogResponse(
    UUID id,
    UUID organizationId,
    UUID actorUserId,
    String actorName,
    String actorRole,
    UUID departmentId,
    String departmentName,
    String action,
    String entityType,
    String entityId,
    String entityDisplay,
    AuditOutcome outcome,
    String reason,
    String ipAddress,
    String correlationId,
    String previousState,
    String newState,
    String metadata,
    long sequenceNumber,
    String previousHash,
    String recordHash,
    Instant createdAt
) {
    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(
            log.getId(),
            log.getOrganizationId(),
            log.getActorUserId(),
            log.getActorName(),
            log.getActorRole(),
            log.getDepartmentId(),
            log.getDepartmentName(),
            log.getAction(),
            log.getEntityType(),
            log.getEntityId(),
            log.getEntityDisplay(),
            log.getOutcome(),
            log.getReason(),
            log.getIpAddress(),
            log.getCorrelationId(),
            log.getPreviousState(),
            log.getNewState(),
            log.getMetadata(),
            log.getSequenceNumber(),
            log.getPreviousHash(),
            log.getRecordHash(),
            log.getCreatedAt()
        );
    }
}
