package com.flowforge.workflowengine.engine;

import com.flowforge.workflow.StepType;
import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflow.WorkflowVersion;
import com.flowforge.workflowengine.ExecutionEventType;
import com.flowforge.workflowengine.InstanceStatus;
import com.flowforge.workflowengine.entity.WorkflowExecutionEvent;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import com.flowforge.workflowengine.event.ApprovalStepReachedEvent;
import com.flowforge.workflowengine.event.WorkflowInstanceCompletedEvent;
import com.flowforge.workflowengine.exception.InvalidTransitionException;
import com.flowforge.workflowengine.exception.MaxTransitionsExceededException;
import com.flowforge.workflowengine.repository.WorkflowExecutionEventRepository;
import com.flowforge.workflowengine.transition.TransitionResolver;
import com.flowforge.workflowengine.transition.TransitionResolver.WorkflowJsonMapperBridge;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/**
 * Executes a single workflow step and records execution events.
 * Dispatches by {@link StepType}; never executes arbitrary code.
 */
@Component
@RequiredArgsConstructor
public class StepExecutor {

    private final WorkflowExecutionEventRepository eventRepository;
    private final TransitionResolver transitionResolver;
    private final WorkflowJsonMapperBridge jsonMapperBridge;
    private final ApplicationEventPublisher eventPublisher;

    @Value("${flowforge.engine.max-auto-transitions:20}")
    private int maxAutoTransitions;

    /**
     * Execute a step, mutate the instance state, record events, and return
     * a {@link StepExecutionResult} indicating what to do next.
     */
    public StepExecutionResult execute(
        WorkflowInstance instance,
        WorkflowStep step,
        WorkflowVersion version,
        Map<String, Object> formData,
        int[] transitionCounter
    ) {
        // Guard against infinite loops
        if (transitionCounter[0] >= maxAutoTransitions) {
            recordEvent(instance, ExecutionEventType.WORKFLOW_FAILED, step,
                "Maximum auto-transitions (" + maxAutoTransitions + ") exceeded");
            instance.setStatus(InstanceStatus.FAILED);
            throw new MaxTransitionsExceededException(
                "Workflow execution exceeded the maximum allowed auto-transitions ("
                + maxAutoTransitions + "). Possible infinite loop detected.");
        }

        StepType stepType = step.getStepType();
        recordEvent(instance, ExecutionEventType.STEP_ENTERED, step,
            "Entered step: " + step.getName() + " [" + stepType + "]");

        return switch (stepType) {
            case START     -> executeStart(instance, step, version, formData, transitionCounter);
            case APPROVAL  -> executeApproval(instance, step);
            case CONDITION -> executeCondition(instance, step, version, formData, transitionCounter);
            case END       -> executeEnd(instance, step);
        };
    }

    // -------------------------------------------------------------------------
    // Step type handlers
    // -------------------------------------------------------------------------

    private StepExecutionResult executeStart(
        WorkflowInstance instance,
        WorkflowStep step,
        WorkflowVersion version,
        Map<String, Object> formData,
        int[] counter
    ) {
        counter[0]++;
        try {
            WorkflowStep nextStep = transitionResolver.resolveNext(step, version, formData, jsonMapperBridge);
            recordEvent(instance, ExecutionEventType.TRANSITION_EXECUTED, step,
                "Transition: " + step.getStepKey() + " → " + nextStep.getStepKey());
            instance.setCurrentStep(nextStep);
            return execute(instance, nextStep, version, formData, counter);
        } catch (InvalidTransitionException ex) {
            recordEvent(instance, ExecutionEventType.WORKFLOW_FAILED, step, ex.getMessage());
            instance.setStatus(InstanceStatus.FAILED);
            throw ex;
        }
    }

    private StepExecutionResult executeApproval(WorkflowInstance instance, WorkflowStep step) {
        instance.setStatus(InstanceStatus.WAITING_FOR_APPROVAL);
        instance.setCurrentStep(step);
        recordEvent(instance, ExecutionEventType.APPROVAL_REQUIRED, step,
            "Waiting for approval at step: " + step.getName());
        eventPublisher.publishEvent(new ApprovalStepReachedEvent(instance, step));
        return StepExecutionResult.PAUSE;
    }

    private StepExecutionResult executeCondition(
        WorkflowInstance instance,
        WorkflowStep step,
        WorkflowVersion version,
        Map<String, Object> formData,
        int[] counter
    ) {
        counter[0]++;
        recordEvent(instance, ExecutionEventType.CONDITION_EVALUATED, step,
            "Evaluating conditions at step: " + step.getName());
        try {
            WorkflowStep nextStep = transitionResolver.resolveNext(step, version, formData, jsonMapperBridge);
            recordEvent(instance, ExecutionEventType.TRANSITION_EXECUTED, step,
                "Condition routed: " + step.getStepKey() + " → " + nextStep.getStepKey());
            instance.setCurrentStep(nextStep);
            return execute(instance, nextStep, version, formData, counter);
        } catch (InvalidTransitionException ex) {
            recordEvent(instance, ExecutionEventType.WORKFLOW_FAILED, step, ex.getMessage());
            instance.setStatus(InstanceStatus.FAILED);
            throw ex;
        }
    }

    private StepExecutionResult executeEnd(WorkflowInstance instance, WorkflowStep step) {
        instance.setStatus(InstanceStatus.COMPLETED);
        instance.setCurrentStep(step);
        instance.setCompletedAt(Instant.now());
        recordEvent(instance, ExecutionEventType.WORKFLOW_COMPLETED, step,
            "Workflow completed successfully at step: " + step.getName());
        eventPublisher.publishEvent(new WorkflowInstanceCompletedEvent(instance));
        return StepExecutionResult.TERMINAL;
    }

    // -------------------------------------------------------------------------
    // Event helper
    // -------------------------------------------------------------------------

    private void recordEvent(WorkflowInstance instance, ExecutionEventType type,
                             WorkflowStep step, String description) {
        WorkflowExecutionEvent event = new WorkflowExecutionEvent();
        event.setInstance(instance);
        event.setEventType(type);
        event.setStep(step);
        event.setActor(instance.getInitiatedBy());
        event.setDescription(description);
        event.setOccurredAt(Instant.now());
        eventRepository.save(event);
    }
}
