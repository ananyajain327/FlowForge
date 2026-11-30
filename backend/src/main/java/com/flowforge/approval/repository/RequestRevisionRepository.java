package com.flowforge.approval.repository;

import com.flowforge.approval.entity.RequestRevision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface RequestRevisionRepository extends JpaRepository<RequestRevision, UUID> {

    @Query("""
        SELECT r FROM RequestRevision r
        JOIN FETCH r.submittedBy
        WHERE r.request.id = :requestId AND r.organizationId = :orgId
        ORDER BY r.revisionNumber DESC
        """)
    List<RequestRevision> findByRequestIdAndOrgOrderByRevisionNumberDesc(
        @Param("requestId") UUID requestId,
        @Param("orgId") UUID orgId
    );

    long countByRequestId(UUID requestId);
}
