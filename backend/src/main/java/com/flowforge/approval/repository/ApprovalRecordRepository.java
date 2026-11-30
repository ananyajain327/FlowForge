package com.flowforge.approval.repository;

import com.flowforge.approval.ApprovalDecision;
import com.flowforge.approval.entity.ApprovalRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ApprovalRecordRepository extends JpaRepository<ApprovalRecord, UUID> {

    @Query("""
        SELECT a FROM ApprovalRecord a
        JOIN FETCH a.approver
        JOIN FETCH a.workflowStep
        JOIN FETCH a.task
        LEFT JOIN FETCH a.delegatedFrom
        LEFT JOIN FETCH a.delegatedTo
        WHERE a.request.id = :requestId AND a.organizationId = :orgId
        ORDER BY a.decidedAt ASC
        """)
    List<ApprovalRecord> findByRequestIdAndOrgOrderByDecidedAtAsc(
        @Param("requestId") UUID requestId,
        @Param("orgId") UUID orgId
    );

    @Query("""
        SELECT a FROM ApprovalRecord a
        JOIN FETCH a.approver
        JOIN FETCH a.workflowStep
        LEFT JOIN FETCH a.delegatedFrom
        LEFT JOIN FETCH a.delegatedTo
        WHERE a.task.id = :taskId AND a.organizationId = :orgId
        ORDER BY a.decidedAt ASC
        """)
    List<ApprovalRecord> findByTaskIdAndOrgOrderByDecidedAtAsc(
        @Param("taskId") UUID taskId,
        @Param("orgId") UUID orgId
    );

    boolean existsByTaskIdAndDecisionIn(UUID taskId, List<ApprovalDecision> decisions);
}
