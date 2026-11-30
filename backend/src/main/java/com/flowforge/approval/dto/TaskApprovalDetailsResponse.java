package com.flowforge.approval.dto;

import com.flowforge.approval.PolicyExecutionStatus;
import com.flowforge.task.TaskStatus;
import com.flowforge.workflow.ApprovalPolicy;

import java.util.List;
import java.util.UUID;

public record TaskApprovalDetailsResponse(
    UUID taskId,
    String taskNumber,
    TaskStatus taskStatus,
    ApprovalPolicy policy,
    PolicyExecutionStatus policyStatus,
    int requiredApprovals,
    int approvedCount,
    int rejectedCount,
    boolean allowDelegation,
    boolean canAct,
    List<ApprovalRecordDto> decisions,
    List<DelegationRecordDto> delegations
) {}
