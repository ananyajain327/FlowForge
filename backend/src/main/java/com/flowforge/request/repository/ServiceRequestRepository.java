package com.flowforge.request.repository;

import com.flowforge.request.RequestStatus;
import com.flowforge.request.entity.ServiceRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ServiceRequestRepository extends JpaRepository<ServiceRequest, UUID> {

    @Query("""
        SELECT r FROM ServiceRequest r
        JOIN FETCH r.workflow
        LEFT JOIN FETCH r.workflowVersion
        LEFT JOIN FETCH r.workflowInstance wi
        LEFT JOIN FETCH wi.currentStep
        JOIN FETCH r.requester
        LEFT JOIN FETCH r.department
        WHERE r.id = :id AND r.organizationId = :orgId
        """)
    Optional<ServiceRequest> findByIdAndOrganizationIdWithDetails(
        @Param("id") UUID id,
        @Param("orgId") UUID orgId
    );

    Optional<ServiceRequest> findByWorkflowInstanceId(UUID workflowInstanceId);

    boolean existsByOrganizationIdAndIdempotencyKey(UUID organizationId, String idempotencyKey);

    Optional<ServiceRequest> findByOrganizationIdAndIdempotencyKey(UUID organizationId, String idempotencyKey);

    @Query(
        value = """
            SELECT r FROM ServiceRequest r
            JOIN FETCH r.workflow
            LEFT JOIN FETCH r.workflowInstance wi
            LEFT JOIN FETCH wi.currentStep
            JOIN FETCH r.requester
            LEFT JOIN FETCH r.department
            WHERE r.organizationId = :orgId
              AND (:status IS NULL OR r.status = :status)
              AND (:workflowId IS NULL OR r.workflow.id = :workflowId)
              AND (:departmentId IS NULL OR r.department.id = :departmentId)
              AND (:requesterId IS NULL OR r.requester.id = :requesterId)
              AND (:fromDate IS NULL OR r.createdAt >= :fromDate)
              AND (:toDate IS NULL OR r.createdAt <= :toDate)
              AND (:search IS NULL
                   OR LOWER(r.requestNumber) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(r.title) LIKE LOWER(CONCAT('%', :search, '%')))
            """,
        countQuery = """
            SELECT COUNT(r) FROM ServiceRequest r
            WHERE r.organizationId = :orgId
              AND (:status IS NULL OR r.status = :status)
              AND (:workflowId IS NULL OR r.workflow.id = :workflowId)
              AND (:departmentId IS NULL OR r.department.id = :departmentId)
              AND (:requesterId IS NULL OR r.requester.id = :requesterId)
              AND (:fromDate IS NULL OR r.createdAt >= :fromDate)
              AND (:toDate IS NULL OR r.createdAt <= :toDate)
              AND (:search IS NULL
                   OR LOWER(r.requestNumber) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(r.title) LIKE LOWER(CONCAT('%', :search, '%')))
            """
    )
    Page<ServiceRequest> searchRequests(
        @Param("orgId") UUID orgId,
        @Param("status") RequestStatus status,
        @Param("workflowId") UUID workflowId,
        @Param("departmentId") UUID departmentId,
        @Param("requesterId") UUID requesterId,
        @Param("fromDate") Instant fromDate,
        @Param("toDate") Instant toDate,
        @Param("search") String search,
        Pageable pageable
    );

    long countByOrganizationId(UUID organizationId);

    long countByOrganizationIdAndStatus(UUID organizationId, RequestStatus status);

    long countByOrganizationIdAndRequesterId(UUID organizationId, UUID requesterId);

    long countByOrganizationIdAndRequesterIdAndStatus(UUID organizationId, UUID requesterId, RequestStatus status);

    long countByOrganizationIdAndDepartmentId(UUID organizationId, UUID departmentId);

    long countByOrganizationIdAndDepartmentIdAndStatus(UUID organizationId, UUID departmentId, RequestStatus status);

    @Query("""
        SELECT r.status, COUNT(r)
        FROM ServiceRequest r
        WHERE r.organizationId = :orgId
        GROUP BY r.status
        """)
    List<Object[]> countGroupedByStatus(@Param("orgId") UUID orgId);
}
