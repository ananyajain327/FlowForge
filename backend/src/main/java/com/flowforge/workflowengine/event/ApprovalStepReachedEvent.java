package com.flowforge.workflowengine.event;

import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflowengine.entity.WorkflowInstance;

public record ApprovalStepReachedEvent(
    WorkflowInstance instance,
    WorkflowStep step
) {}
