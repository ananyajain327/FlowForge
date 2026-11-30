package com.flowforge.workflowengine.dto;

import com.flowforge.workflow.ApprovalPolicy;
import com.flowforge.workflow.AssigneeType;
import com.flowforge.workflow.StepType;
import com.flowforge.workflowengine.InstanceStatus;

import java.util.UUID;

public record CurrentStepResponse(
    UUID instanceId,
    InstanceStatus instanceStatus,
    UUID stepId,
    String stepKey,
    String stepName,
    String stepDescription,
    StepType stepType,
    AssigneeType assigneeType,
    ApprovalPolicy approvalPolicy,
    Integer approvalDeadlineHours
) {}
