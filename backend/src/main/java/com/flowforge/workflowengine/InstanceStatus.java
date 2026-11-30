package com.flowforge.workflowengine;

public enum InstanceStatus {
    RUNNING,
    WAITING_FOR_APPROVAL,
    COMPLETED,
    REJECTED,
    CANCELLED,
    FAILED
}
