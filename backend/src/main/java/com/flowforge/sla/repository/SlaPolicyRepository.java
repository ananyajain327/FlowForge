package com.flowforge.sla.repository;

import com.flowforge.sla.entity.SlaPolicy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface SlaPolicyRepository extends JpaRepository<SlaPolicy, UUID> {

    @Query("""
        SELECT p FROM SlaPolicy p
        LEFT JOIN FETCH p.workflow
        LEFT JOIN FETCH p.workflowStep
        WHERE p.id = :id AND p.organizationId = :orgId
        """)
    Optional<SlaPolicy> findByIdAndOrganizationIdWithDetails(
        @Param("id") UUID id,
        @Param("orgId") UUID orgId
    );

    @Query(
        value = """
            SELECT p FROM SlaPolicy p
            LEFT JOIN FETCH p.workflow w
            LEFT JOIN FETCH p.workflowStep ws
            WHERE p.organizationId = :orgId
              AND (:active IS NULL OR p.active = :active)
              AND (:workflowId IS NULL OR w.id = :workflowId)
              AND (:search IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%')))
            """,
        countQuery = """
            SELECT COUNT(p) FROM SlaPolicy p
            LEFT JOIN p.workflow w
            WHERE p.organizationId = :orgId
              AND (:active IS NULL OR p.active = :active)
              AND (:workflowId IS NULL OR w.id = :workflowId)
              AND (:search IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%')))
            """
    )
    Page<SlaPolicy> searchPolicies(
        @Param("orgId") UUID orgId,
        @Param("active") Boolean active,
        @Param("workflowId") UUID workflowId,
        @Param("search") String search,
        Pageable pageable
    );

    Optional<SlaPolicy> findFirstByOrganizationIdAndWorkflowStepIdAndActiveTrueOrderByUpdatedAtDesc(
        UUID organizationId,
        UUID workflowStepId
    );

    Optional<SlaPolicy> findFirstByOrganizationIdAndWorkflowIdAndWorkflowStepIsNullAndActiveTrueOrderByUpdatedAtDesc(
        UUID organizationId,
        UUID workflowId
    );
}
