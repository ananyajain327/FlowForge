package com.flowforge.request.repository;

import com.flowforge.request.entity.RequestActivity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface RequestActivityRepository extends JpaRepository<RequestActivity, UUID> {

    @Query("""
        SELECT a FROM RequestActivity a
        LEFT JOIN FETCH a.actor
        WHERE a.request.id = :requestId AND a.organizationId = :orgId
        ORDER BY a.occurredAt ASC
        """)
    List<RequestActivity> findByRequestIdAndOrgOrderByOccurredAtAsc(
        @Param("requestId") UUID requestId,
        @Param("orgId") UUID orgId
    );

    void deleteByRequestId(UUID requestId);
}
