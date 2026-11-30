package com.flowforge.sla.repository;

import com.flowforge.sla.entity.EscalationRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EscalationRecordRepository extends JpaRepository<EscalationRecord, UUID> {

    @Query("""
        SELECT e FROM EscalationRecord e
        JOIN FETCH e.task t
        LEFT JOIN FETCH e.request r
        LEFT JOIN FETCH e.targetUser tu
        WHERE e.id = :id AND e.organizationId = :orgId
        """)
    Optional<EscalationRecord> findByIdAndOrganizationIdWithDetails(
        @Param("id") UUID id,
        @Param("orgId") UUID orgId
    );

    @Query(
        value = """
            SELECT e FROM EscalationRecord e
            JOIN FETCH e.task t
            JOIN FETCH t.workflowInstance wi
            JOIN FETCH wi.workflow wf
            LEFT JOIN FETCH e.request r
            LEFT JOIN FETCH e.targetUser tu
            WHERE e.organizationId = :orgId
              AND (:level IS NULL OR e.escalationLevel = :level)
              AND (:workflowId IS NULL OR wf.id = :workflowId)
            """,
        countQuery = """
            SELECT COUNT(e) FROM EscalationRecord e
            JOIN e.task t
            JOIN t.workflowInstance wi
            JOIN wi.workflow wf
            WHERE e.organizationId = :orgId
              AND (:level IS NULL OR e.escalationLevel = :level)
              AND (:workflowId IS NULL OR wf.id = :workflowId)
            """
    )
    Page<EscalationRecord> searchEscalations(
        @Param("orgId") UUID orgId,
        @Param("level") Integer level,
        @Param("workflowId") UUID workflowId,
        Pageable pageable
    );

    @Query("""
        SELECT e FROM EscalationRecord e
        LEFT JOIN FETCH e.targetUser
        WHERE e.task.id = :taskId AND e.organizationId = :orgId
        ORDER BY e.escalatedAt ASC
        """)
    List<EscalationRecord> findByTaskIdAndOrgOrderByEscalatedAtAsc(
        @Param("taskId") UUID taskId,
        @Param("orgId") UUID orgId
    );

    boolean existsBySlaRecordIdAndEscalationLevel(UUID slaRecordId, int escalationLevel);

    long countByOrganizationIdAndEscalatedAtAfter(UUID organizationId, Instant after);

    long countByOrganizationId(UUID organizationId);
}
