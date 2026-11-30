package com.flowforge.workflow;

/**
 * Approval completion policy for an approval step.
 * Architecture allows extending with MAJORITY, SEQUENTIAL, and PARALLEL in later phases.
 */
public enum ApprovalPolicy {
    ANY_ONE,
    ALL_APPROVERS,
    SEQUENTIAL,
    PARALLEL
}
