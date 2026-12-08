package com.flowforge.workflowengine.repository;

import com.flowforge.workflowengine.InstanceStatus;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface WorkflowInstanceRepository extends JpaRepository<WorkflowInstance, UUID> {

    @Query("""
        SELECT i FROM WorkflowInstance i
        JOIN FETCH i.workflow
        JOIN FETCH i.workflowVersion
        JOIN FETCH i.initiatedBy
        LEFT JOIN FETCH i.currentStep
        WHERE i.id = :id AND i.organizationId = :orgId
        """)
    Optional<WorkflowInstance> findByIdAndOrganizationId(
        @Param("id") UUID id,
        @Param("orgId") UUID orgId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT i FROM WorkflowInstance i
        WHERE i.id = :id AND i.organizationId = :orgId
        """)
    Optional<WorkflowInstance> findByIdAndOrganizationIdForUpdate(
        @Param("id") UUID id,
        @Param("orgId") UUID orgId
    );

    @Query(
        value = """
            SELECT i FROM WorkflowInstance i
            JOIN FETCH i.workflow
            JOIN FETCH i.initiatedBy
            LEFT JOIN FETCH i.currentStep
            WHERE i.organizationId = :orgId
              AND (:status IS NULL OR i.status = :status)
              AND (:workflowId IS NULL OR i.workflow.id = :workflowId)
              AND (:initiatedById IS NULL OR i.initiatedBy.id = :initiatedById)
            """,
        countQuery = """
            SELECT COUNT(i) FROM WorkflowInstance i
            WHERE i.organizationId = :orgId
              AND (:status IS NULL OR i.status = :status)
              AND (:workflowId IS NULL OR i.workflow.id = :workflowId)
              AND (:initiatedById IS NULL OR i.initiatedBy.id = :initiatedById)
            """
    )
    Page<WorkflowInstance> searchInstances(
        @Param("orgId") UUID orgId,
        @Param("status") InstanceStatus status,
        @Param("workflowId") UUID workflowId,
        @Param("initiatedById") UUID initiatedById,
        Pageable pageable
    );

    boolean existsByOrganizationIdAndIdempotencyKey(UUID organizationId, String idempotencyKey);
}
