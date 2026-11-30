package com.flowforge.workflowengine.event;

import com.flowforge.user.User;
import com.flowforge.workflowengine.entity.WorkflowInstance;

public record WorkflowInstanceCancelledEvent(
    WorkflowInstance instance,
    User actor,
    String reason
) {}
