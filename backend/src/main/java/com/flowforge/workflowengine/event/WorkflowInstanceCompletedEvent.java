package com.flowforge.workflowengine.event;

import com.flowforge.workflowengine.entity.WorkflowInstance;

public record WorkflowInstanceCompletedEvent(
    WorkflowInstance instance
) {}
