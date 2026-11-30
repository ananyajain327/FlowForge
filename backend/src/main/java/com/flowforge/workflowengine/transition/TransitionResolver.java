package com.flowforge.workflowengine.transition;

import com.flowforge.workflow.TransitionRouteType;
import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflow.WorkflowTransition;
import com.flowforge.workflow.WorkflowTransitionRepository;
import com.flowforge.workflow.WorkflowVersion;
import com.flowforge.workflow.dto.ConditionGroupDto;
import com.flowforge.workflowengine.condition.ConditionEvaluator;
import com.flowforge.workflowengine.exception.InvalidTransitionException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Resolves the next {@link WorkflowStep} from the current step by evaluating
 * configured transitions in priority order.
 */
@Component
@RequiredArgsConstructor
public class TransitionResolver {

    private final WorkflowTransitionRepository transitionRepository;
    private final ConditionEvaluator conditionEvaluator;

    /**
     * Find and return the next step to execute after {@code currentStep}.
     *
     * @param currentStep The step that just finished execution.
     * @param version     The pinned workflow version being executed.
     * @param formData    The submitted form data map (used for CONDITION routes).
     * @return The next {@link WorkflowStep} to process.
     * @throws InvalidTransitionException if no matching transition is found.
     */
    public WorkflowStep resolveNext(
        WorkflowStep currentStep,
        WorkflowVersion version,
        Map<String, Object> formData,
        WorkflowJsonMapperBridge jsonMapper
    ) {
        List<WorkflowTransition> transitions =
            transitionRepository.findByWorkflowVersionIdWithSteps(version.getId());

        // Filter to only transitions that originate from currentStep
        List<WorkflowTransition> candidates = transitions.stream()
            .filter(t -> t.getFromStep().getId().equals(currentStep.getId()))
            .toList();

        if (candidates.isEmpty()) {
            throw new InvalidTransitionException(
                "No outgoing transitions configured for step '" + currentStep.getStepKey() + "'");
        }

        WorkflowTransition defaultTransition = null;

        for (WorkflowTransition t : candidates) {
            switch (t.getRouteType()) {
                case NEXT -> {
                    // Unconditional — always taken
                    return t.getToStep();
                }
                case CONDITION_TRUE -> {
                    ConditionGroupDto group = jsonMapper.readConditionGroup(t.getConditionGroupJson());
                    if (conditionEvaluator.evaluate(group, formData)) {
                        return t.getToStep();
                    }
                }
                case CONDITION_FALSE, DEFAULT -> {
                    // Keep as fallback; prefer the first found
                    if (defaultTransition == null) {
                        defaultTransition = t;
                    }
                }
            }
        }

        if (defaultTransition != null) {
            return defaultTransition.getToStep();
        }

        throw new InvalidTransitionException(
            "No matching transition from step '" + currentStep.getStepKey()
            + "' for the given form data");
    }

    /**
     * Thin bridge to avoid a circular Spring bean dependency between this class
     * and WorkflowJsonMapper which is in the workflow package.
     * Implementations are provided by {@link WorkflowJsonMapperBridgeImpl}.
     */
    public interface WorkflowJsonMapperBridge {
        ConditionGroupDto readConditionGroup(String json);
    }
}
