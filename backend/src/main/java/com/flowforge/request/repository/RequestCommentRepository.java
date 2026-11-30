package com.flowforge.request.repository;

import com.flowforge.request.entity.RequestComment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RequestCommentRepository extends JpaRepository<RequestComment, UUID> {

    @Query("""
        SELECT c FROM RequestComment c
        JOIN FETCH c.author
        WHERE c.request.id = :requestId AND c.organizationId = :orgId
        ORDER BY c.createdAt ASC
        """)
    List<RequestComment> findByRequestIdAndOrgOrderByCreatedAtAsc(
        @Param("requestId") UUID requestId,
        @Param("orgId") UUID orgId
    );

    Optional<RequestComment> findByIdAndRequestIdAndOrganizationId(UUID id, UUID requestId, UUID organizationId);

    void deleteByRequestId(UUID requestId);
}
