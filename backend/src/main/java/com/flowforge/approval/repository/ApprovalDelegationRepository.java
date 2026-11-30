package com.flowforge.approval.repository;

import com.flowforge.approval.entity.ApprovalDelegation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ApprovalDelegationRepository extends JpaRepository<ApprovalDelegation, UUID> {

    @Query("""
        SELECT d FROM ApprovalDelegation d
        JOIN FETCH d.fromUser
        JOIN FETCH d.toUser
        WHERE d.task.id = :taskId AND d.organizationId = :orgId
        ORDER BY d.delegatedAt ASC
        """)
    List<ApprovalDelegation> findByTaskIdAndOrgOrderByDelegatedAtAsc(
        @Param("taskId") UUID taskId,
        @Param("orgId") UUID orgId
    );

    boolean existsByTaskIdAndToUserId(UUID taskId, UUID toUserId);
}
