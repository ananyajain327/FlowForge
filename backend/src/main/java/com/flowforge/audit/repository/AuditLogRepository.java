package com.flowforge.audit.repository;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.audit.entity.AuditLog;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID>, JpaSpecificationExecutor<AuditLog> {

    Optional<AuditLog> findByIdAndOrganizationId(UUID id, UUID organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AuditLog> findTopByOrganizationIdOrderBySequenceNumberDesc(UUID organizationId);

    List<AuditLog> findByOrganizationIdOrderBySequenceNumberAsc(UUID organizationId);

    long countByOrganizationId(UUID organizationId);

    long countByOrganizationIdAndCreatedAtAfter(UUID organizationId, Instant after);

    long countByOrganizationIdAndOutcome(UUID organizationId, AuditOutcome outcome);

    List<AuditLog> findTop10ByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);
}
