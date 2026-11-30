package com.flowforge.workflow;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowRepository extends JpaRepository<Workflow, UUID> {

    @Query("""
        SELECT w FROM Workflow w
        JOIN FETCH w.createdBy
        JOIN FETCH w.updatedBy
        WHERE w.id = :id AND w.organization.id = :organizationId
        """)
    Optional<Workflow> findByIdAndOrganizationIdWithDetails(
        @Param("id") UUID id,
        @Param("organizationId") UUID organizationId
    );

    @Query(
        value = """
            SELECT w FROM Workflow w
            JOIN FETCH w.createdBy
            JOIN FETCH w.updatedBy
            WHERE w.organization.id = :organizationId
              AND (:status IS NULL OR w.status = :status)
              AND (:onlyPublished = false OR w.status = com.flowforge.workflow.WorkflowStatus.PUBLISHED)
              AND (:category IS NULL OR LOWER(w.category) = LOWER(:category))
              AND (:search IS NULL OR LOWER(w.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(w.code) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(COALESCE(w.description, '')) LIKE LOWER(CONCAT('%', :search, '%')))
            """,
        countQuery = """
            SELECT COUNT(w) FROM Workflow w
            WHERE w.organization.id = :organizationId
              AND (:status IS NULL OR w.status = :status)
              AND (:onlyPublished = false OR w.status = com.flowforge.workflow.WorkflowStatus.PUBLISHED)
              AND (:category IS NULL OR LOWER(w.category) = LOWER(:category))
              AND (:search IS NULL OR LOWER(w.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(w.code) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(COALESCE(w.description, '')) LIKE LOWER(CONCAT('%', :search, '%')))
            """
    )
    Page<Workflow> searchWorkflows(
        @Param("organizationId") UUID organizationId,
        @Param("status") WorkflowStatus status,
        @Param("onlyPublished") boolean onlyPublished,
        @Param("category") String category,
        @Param("search") String search,
        Pageable pageable
    );

    boolean existsByOrganizationIdAndCodeIgnoreCase(UUID organizationId, String code);

    boolean existsByOrganizationIdAndCodeIgnoreCaseAndIdNot(UUID organizationId, String code, UUID id);

    long countByOrganizationId(UUID organizationId);

    long countByOrganizationIdAndStatus(UUID organizationId, WorkflowStatus status);

    @Query("""
        SELECT DISTINCT w.category FROM Workflow w
        WHERE w.organization.id = :organizationId
        ORDER BY w.category ASC
        """)
    List<String> findDistinctCategoriesByOrganizationId(@Param("organizationId") UUID organizationId);

    @Query("""
        SELECT w FROM Workflow w
        JOIN FETCH w.createdBy
        JOIN FETCH w.updatedBy
        WHERE w.organization.id = :organizationId
        ORDER BY w.updatedAt DESC
        """)
    List<Workflow> findTopRecentlyUpdatedByOrganizationId(
        @Param("organizationId") UUID organizationId,
        Pageable pageable
    );
}
