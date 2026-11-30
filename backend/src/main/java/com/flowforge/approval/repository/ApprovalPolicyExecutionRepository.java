package com.flowforge.approval.repository;

import com.flowforge.approval.entity.ApprovalPolicyExecution;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ApprovalPolicyExecutionRepository extends JpaRepository<ApprovalPolicyExecution, UUID> {

    Optional<ApprovalPolicyExecution> findTopByWorkflowInstanceIdAndWorkflowStepIdOrderByRoundNumberDesc(
        UUID workflowInstanceId,
        UUID workflowStepId
    );
}
