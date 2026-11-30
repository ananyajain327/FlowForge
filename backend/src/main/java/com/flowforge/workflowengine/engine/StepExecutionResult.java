package com.flowforge.workflowengine.engine;

/**
 * Result returned by {@link StepExecutor} after processing a single workflow step.
 */
public enum StepExecutionResult {
    /** Execution should continue to the next step. */
    CONTINUE,
    /** Execution is paused — waiting for external action (e.g. approval). */
    PAUSE,
    /** Execution has reached a terminal state (END step or FAILED). */
    TERMINAL
}
