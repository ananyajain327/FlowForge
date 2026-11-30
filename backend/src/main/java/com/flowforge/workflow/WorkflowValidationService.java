package com.flowforge.workflow;

import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.dto.ConditionGroupDto;
import com.flowforge.workflow.dto.ConditionRuleDto;
import com.flowforge.workflow.dto.FieldValidationDto;
import com.flowforge.workflow.dto.FormDefinitionDto;
import com.flowforge.workflow.dto.FormFieldDto;
import com.flowforge.workflow.dto.SlaConfigDto;
import com.flowforge.workflow.dto.WorkflowStepDto;
import com.flowforge.workflow.dto.WorkflowTransitionDto;
import com.flowforge.workflow.dto.WorkflowValidationResponse;
import com.flowforge.workflow.dto.WorkflowValidationResponse.ValidationIssue;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class WorkflowValidationService {

    private static final Pattern FIELD_KEY_PATTERN = Pattern.compile("^[a-zA-Z][a-zA-Z0-9_]*$");
    private static final Pattern SCRIPT_GUARD_PATTERN = Pattern.compile(
        "(?i)(<script|javascript:|eval\\s*\\(|new\\s+function|drop\\s+table|select\\s+.*from)"
    );
    private static final Set<String> BUILT_IN_CONDITION_FIELDS = Set.of(
        "request.department",
        "request.priority",
        "request.requester_role"
    );

    private final RoleRepository roleRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public WorkflowValidationResponse validate(
        UUID organizationId,
        String workflowName,
        SlaConfigDto slaConfig,
        FormDefinitionDto form,
        List<WorkflowStepDto> steps,
        List<WorkflowTransitionDto> transitions
    ) {
        List<ValidationIssue> errors = new ArrayList<>();
        List<ValidationIssue> warnings = new ArrayList<>();

        if (workflowName == null || workflowName.isBlank()) {
            errors.add(new ValidationIssue(null, null, "WORKFLOW_NAME_REQUIRED", "Workflow name is required."));
        }

        validateSla(slaConfig, errors);
        Set<String> validFieldKeys = validateForm(form, errors, warnings);

        List<WorkflowStepDto> safeSteps = steps == null ? List.of() : steps;
        List<WorkflowTransitionDto> safeTransitions = transitions == null ? List.of() : transitions;

        Map<String, WorkflowStepDto> stepByKey = indexAndValidateSteps(
            organizationId, safeSteps, errors
        );
        Map<String, List<WorkflowTransitionDto>> outgoing = new HashMap<>();
        Map<String, List<WorkflowTransitionDto>> incoming = new HashMap<>();

        validateTransitions(
            safeTransitions, stepByKey, validFieldKeys, outgoing, incoming, errors
        );
        validateStepRouting(stepByKey, outgoing, incoming, errors);
        validateGraphConnectivityAndCycles(stepByKey, outgoing, incoming, errors);

        return new WorkflowValidationResponse(errors.isEmpty(), List.copyOf(errors), List.copyOf(warnings));
    }

    private void validateSla(SlaConfigDto slaConfig, List<ValidationIssue> errors) {
        if (slaConfig == null) {
            return;
        }
        if (slaConfig.defaultTargetHours() != null && slaConfig.reminderBeforeHours() != null
            && slaConfig.reminderBeforeHours() >= slaConfig.defaultTargetHours()) {
            errors.add(new ValidationIssue(
                null, null, "SLA_REMINDER_INVALID",
                "SLA reminder hours must be less than the target SLA hours."
            ));
        }
    }

    private Set<String> validateForm(
        FormDefinitionDto form,
        List<ValidationIssue> errors,
        List<ValidationIssue> warnings
    ) {
        Set<String> fieldKeys = new HashSet<>();
        if (form == null || form.fields() == null || form.fields().isEmpty()) {
            warnings.add(new ValidationIssue(
                null, null, "FORM_EMPTY",
                "No dynamic form fields are configured yet; requesters will submit without custom form inputs."
            ));
            return fieldKeys;
        }

        Set<String> normalizedKeys = new HashSet<>();
        for (FormFieldDto field : form.fields()) {
            String key = field.fieldKey();
            if (key == null || key.isBlank()) {
                errors.add(new ValidationIssue(null, null, "FIELD_KEY_REQUIRED", "Every form field must have a field key."));
                continue;
            }
            if (!FIELD_KEY_PATTERN.matcher(key).matches()) {
                errors.add(new ValidationIssue(
                    null, key, "FIELD_KEY_FORMAT",
                    "Field key '" + key + "' must start with a letter and contain only letters, digits, or underscores."
                ));
            }
            String lower = key.toLowerCase(Locale.ROOT);
            if (!normalizedKeys.add(lower)) {
                errors.add(new ValidationIssue(
                    null, key, "DUPLICATE_FIELD_KEY",
                    "Duplicate form field key '" + key + "' is not allowed."
                ));
            } else {
                fieldKeys.add(key);
            }

            if (field.label() == null || field.label().isBlank()) {
                errors.add(new ValidationIssue(null, key, "FIELD_LABEL_REQUIRED", "Field '" + key + "' requires a label."));
            }

            if ((field.fieldType() == FormFieldType.SELECT || field.fieldType() == FormFieldType.RADIO)
                && (field.options() == null || field.options().isEmpty())) {
                errors.add(new ValidationIssue(
                    null, key, "FIELD_OPTIONS_REQUIRED",
                    "Field '" + key + "' (" + field.fieldType() + ") requires at least one selectable option."
                ));
            }

            FieldValidationDto val = field.validation();
            if (val != null) {
                if (val.minValue() != null && val.maxValue() != null && val.minValue() > val.maxValue()) {
                    errors.add(new ValidationIssue(
                        null, key, "FIELD_MIN_MAX_INVALID",
                        "Field '" + key + "' minValue cannot exceed maxValue."
                    ));
                }
                if (val.minLength() != null && val.maxLength() != null && val.minLength() > val.maxLength()) {
                    errors.add(new ValidationIssue(
                        null, key, "FIELD_LENGTH_INVALID",
                        "Field '" + key + "' minLength cannot exceed maxLength."
                    ));
                }
            }
        }
        return fieldKeys;
    }

    private Map<String, WorkflowStepDto> indexAndValidateSteps(
        UUID organizationId,
        List<WorkflowStepDto> steps,
        List<ValidationIssue> errors
    ) {
        Map<String, WorkflowStepDto> stepByKey = new LinkedHashMap<>();
        int startCount = 0;
        int endCount = 0;

        for (WorkflowStepDto step : steps) {
            String key = step.stepKey();
            if (key == null || key.isBlank()) {
                errors.add(new ValidationIssue(null, null, "STEP_KEY_REQUIRED", "Each workflow step must define a stepKey."));
                continue;
            }
            if (stepByKey.containsKey(key)) {
                errors.add(new ValidationIssue(key, null, "DUPLICATE_STEP_KEY", "Duplicate step key '" + key + "' found."));
                continue;
            }
            stepByKey.put(key, step);

            if (step.name() == null || step.name().isBlank()) {
                errors.add(new ValidationIssue(key, null, "STEP_NAME_REQUIRED", "Step name is required."));
            }

            if (step.stepType() == StepType.START) {
                startCount++;
            } else if (step.stepType() == StepType.END) {
                endCount++;
            } else if (step.stepType() == StepType.APPROVAL) {
                validateApprovalStep(organizationId, step, errors);
            }
        }

        if (startCount == 0) {
            errors.add(new ValidationIssue(null, null, "START_STEP_MISSING", "Workflow must contain a START step."));
        } else if (startCount > 1) {
            errors.add(new ValidationIssue(null, null, "MULTIPLE_START_STEPS", "Workflow can contain only one START step."));
        }

        if (endCount == 0) {
            errors.add(new ValidationIssue(null, null, "END_STEP_MISSING", "Workflow must contain at least one END step."));
        }

        return stepByKey;
    }

    private void validateApprovalStep(
        UUID organizationId,
        WorkflowStepDto step,
        List<ValidationIssue> errors
    ) {
        String key = step.stepKey();
        if (step.assigneeType() == null) {
            errors.add(new ValidationIssue(key, null, "ASSIGNEE_TYPE_REQUIRED", "Approval step requires an assignee type."));
        } else {
            switch (step.assigneeType()) {
                case ROLE -> {
                    if (step.assigneeRole() == null) {
                        errors.add(new ValidationIssue(
                            key, null, "APPROVER_ROLE_REQUIRED", "Approver role has not been configured."
                        ));
                    } else if (roleRepository.findByName(step.assigneeRole()).isEmpty()) {
                        errors.add(new ValidationIssue(
                            key, null, "APPROVER_ROLE_INVALID", "Configured approver role does not exist."
                        ));
                    }
                }
                case USER -> {
                    if (step.assigneeUserId() == null) {
                        errors.add(new ValidationIssue(
                            key, null, "APPROVER_USER_REQUIRED", "Specific approver user must be selected."
                        ));
                    } else {
                        User assignee = userRepository.findByIdAndOrganizationId(step.assigneeUserId(), organizationId)
                            .orElse(null);
                        if (assignee == null) {
                            errors.add(new ValidationIssue(
                                key, null, "APPROVER_USER_NOT_IN_ORG",
                                "Selected approver user does not belong to this organization."
                            ));
                        } else if (!assignee.isActive()) {
                            errors.add(new ValidationIssue(
                                key, null, "APPROVER_USER_INACTIVE",
                                "Selected approver user is currently inactive."
                            ));
                        }
                    }
                }
                case DEPARTMENT_MANAGER, REQUESTER -> {
                    // Resolved dynamically at execution time in Phase 6
                }
            }
        }

        if (step.approvalPolicy() == null) {
            errors.add(new ValidationIssue(
                key, null, "APPROVAL_POLICY_REQUIRED", "Approval policy (ANY_ONE or ALL_APPROVERS) is required."
            ));
        }
    }

    private void validateTransitions(
        List<WorkflowTransitionDto> transitions,
        Map<String, WorkflowStepDto> stepByKey,
        Set<String> validFieldKeys,
        Map<String, List<WorkflowTransitionDto>> outgoing,
        Map<String, List<WorkflowTransitionDto>> incoming,
        List<ValidationIssue> errors
    ) {
        for (WorkflowTransitionDto t : transitions) {
            String from = t.fromStepKey();
            String to = t.toStepKey();
            if (from == null || !stepByKey.containsKey(from)) {
                errors.add(new ValidationIssue(from, null, "INVALID_TRANSITION_SOURCE", "Transition references unknown source step '" + from + "'."));
                continue;
            }
            if (to == null || !stepByKey.containsKey(to)) {
                errors.add(new ValidationIssue(from, null, "INVALID_TRANSITION_TARGET", "Transition references unknown target step '" + to + "'."));
                continue;
            }
            if (from.equals(to)) {
                errors.add(new ValidationIssue(from, null, "SELF_LOOP_NOT_ALLOWED", "Step '" + from + "' cannot transition to itself."));
                continue;
            }

            outgoing.computeIfAbsent(from, k -> new ArrayList<>()).add(t);
            incoming.computeIfAbsent(to, k -> new ArrayList<>()).add(t);

            WorkflowStepDto fromStep = stepByKey.get(from);
            if (fromStep.stepType() == StepType.CONDITION && t.routeType() == TransitionRouteType.CONDITION_TRUE) {
                validateConditionGroup(from, t.conditionGroup(), validFieldKeys, errors);
            } else if (t.conditionGroup() != null && !t.conditionGroup().rules().isEmpty()) {
                validateConditionGroup(from, t.conditionGroup(), validFieldKeys, errors);
            }
        }
    }

    private void validateConditionGroup(
        String stepKey,
        ConditionGroupDto group,
        Set<String> validFieldKeys,
        List<ValidationIssue> errors
    ) {
        if (group == null || group.rules() == null || group.rules().isEmpty()) {
            errors.add(new ValidationIssue(
                stepKey, null, "CONDITION_RULES_REQUIRED",
                "Condition branch must define at least one structured rule."
            ));
            return;
        }

        for (ConditionRuleDto rule : group.rules()) {
            if (rule.fieldKey() == null || rule.fieldKey().isBlank()) {
                errors.add(new ValidationIssue(stepKey, null, "CONDITION_FIELD_REQUIRED", "Condition rule must select a field."));
                continue;
            }
            if (SCRIPT_GUARD_PATTERN.matcher(rule.fieldKey()).find()
                || (rule.value() != null && SCRIPT_GUARD_PATTERN.matcher(rule.value()).find())) {
                errors.add(new ValidationIssue(
                    stepKey, rule.fieldKey(), "UNSAFE_CONDITION_EXPRESSION",
                    "Condition rule contains disallowed script-like syntax."
                ));
                continue;
            }
            if (!validFieldKeys.contains(rule.fieldKey()) && !BUILT_IN_CONDITION_FIELDS.contains(rule.fieldKey())) {
                errors.add(new ValidationIssue(
                    stepKey, rule.fieldKey(), "CONDITION_FIELD_UNKNOWN",
                    "Condition references unknown form field '" + rule.fieldKey() + "'."
                ));
            }
            if (rule.fieldType() == null) {
                errors.add(new ValidationIssue(stepKey, rule.fieldKey(), "CONDITION_FIELD_TYPE_REQUIRED", "Condition rule requires a field type."));
                continue;
            }
            if (rule.operator() == null) {
                errors.add(new ValidationIssue(stepKey, rule.fieldKey(), "CONDITION_OPERATOR_REQUIRED", "Condition rule requires an operator."));
                continue;
            }

            boolean unaryOperator = rule.operator() == ConditionOperator.IS_EMPTY
                || rule.operator() == ConditionOperator.IS_NOT_EMPTY;
            if (!unaryOperator && (rule.value() == null || rule.value().isBlank())) {
                errors.add(new ValidationIssue(
                    stepKey, rule.fieldKey(), "CONDITION_VALUE_REQUIRED",
                    "Condition rule with operator " + rule.operator() + " requires a comparison value."
                ));
            }
            if (rule.fieldType() == ConditionFieldType.NUMBER && !unaryOperator && rule.value() != null) {
                try {
                    Double.parseDouble(rule.value());
                } catch (NumberFormatException ex) {
                    errors.add(new ValidationIssue(
                        stepKey, rule.fieldKey(), "CONDITION_NUMBER_INVALID",
                        "Condition value '" + rule.value() + "' must be a valid number."
                    ));
                }
            }
            if ((rule.operator() == ConditionOperator.GREATER_THAN
                || rule.operator() == ConditionOperator.LESS_THAN
                || rule.operator() == ConditionOperator.GREATER_THAN_OR_EQUAL
                || rule.operator() == ConditionOperator.LESS_THAN_OR_EQUAL)
                && rule.fieldType() != ConditionFieldType.NUMBER
                && rule.fieldType() != ConditionFieldType.DATE) {
                errors.add(new ValidationIssue(
                    stepKey, rule.fieldKey(), "CONDITION_OPERATOR_INCOMPATIBLE",
                    "Comparison operator " + rule.operator() + " is only supported for NUMBER or DATE fields."
                ));
            }
        }
    }

    private void validateStepRouting(
        Map<String, WorkflowStepDto> stepByKey,
        Map<String, List<WorkflowTransitionDto>> outgoing,
        Map<String, List<WorkflowTransitionDto>> incoming,
        List<ValidationIssue> errors
    ) {
        for (WorkflowStepDto step : stepByKey.values()) {
            String key = step.stepKey();
            List<WorkflowTransitionDto> out = outgoing.getOrDefault(key, List.of());
            List<WorkflowTransitionDto> in = incoming.getOrDefault(key, List.of());

            switch (step.stepType()) {
                case START -> {
                    if (!in.isEmpty()) {
                        errors.add(new ValidationIssue(key, null, "START_INCOMING_FORBIDDEN", "START step cannot have incoming transitions."));
                    }
                    if (out.isEmpty()) {
                        errors.add(new ValidationIssue(key, null, "START_OUTGOING_REQUIRED", "START step must connect to a next step."));
                    }
                }
                case END -> {
                    if (!out.isEmpty()) {
                        errors.add(new ValidationIssue(key, null, "END_OUTGOING_FORBIDDEN", "END step cannot have outgoing transitions."));
                    }
                }
                case APPROVAL -> {
                    if (out.isEmpty()) {
                        errors.add(new ValidationIssue(key, null, "APPROVAL_OUTGOING_REQUIRED", "Approval step must connect to a next step."));
                    }
                }
                case CONDITION -> {
                    if (out.size() < 2) {
                        errors.add(new ValidationIssue(
                            key, null, "CONDITION_BRANCHES_REQUIRED",
                            "Condition step must define at least two outgoing branches (THEN and ELSE)."
                        ));
                    } else {
                        boolean hasConditionalBranch = out.stream().anyMatch(
                            t -> t.routeType() == TransitionRouteType.CONDITION_TRUE
                                && t.conditionGroup() != null
                                && !t.conditionGroup().rules().isEmpty()
                        );
                        boolean hasFallbackBranch = out.stream().anyMatch(
                            t -> t.routeType() == TransitionRouteType.CONDITION_FALSE
                                || t.routeType() == TransitionRouteType.DEFAULT
                        );
                        if (!hasConditionalBranch) {
                            errors.add(new ValidationIssue(
                                key, null, "CONDITION_RULE_BRANCH_MISSING",
                                "Condition step requires at least one IF/THEN branch with structured rules."
                            ));
                        }
                        if (!hasFallbackBranch) {
                            errors.add(new ValidationIssue(
                                key, null, "CONDITION_ELSE_BRANCH_MISSING",
                                "Condition step requires an ELSE / fallback branch."
                            ));
                        }
                    }
                }
            }
        }
    }

    private void validateGraphConnectivityAndCycles(
        Map<String, WorkflowStepDto> stepByKey,
        Map<String, List<WorkflowTransitionDto>> outgoing,
        Map<String, List<WorkflowTransitionDto>> incoming,
        List<ValidationIssue> errors
    ) {
        WorkflowStepDto startStep = stepByKey.values().stream()
            .filter(s -> s.stepType() == StepType.START)
            .findFirst()
            .orElse(null);
        if (startStep == null) {
            return;
        }

        // 1. Forward BFS from START to detect orphaned/unreachable steps
        Set<String> reachableFromStart = new HashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        queue.add(startStep.stepKey());
        reachableFromStart.add(startStep.stepKey());

        while (!queue.isEmpty()) {
            String current = queue.poll();
            for (WorkflowTransitionDto t : outgoing.getOrDefault(current, List.of())) {
                if (reachableFromStart.add(t.toStepKey())) {
                    queue.add(t.toStepKey());
                }
            }
        }

        for (String stepKey : stepByKey.keySet()) {
            if (!reachableFromStart.contains(stepKey)) {
                errors.add(new ValidationIssue(
                    stepKey, null, "ORPHANED_STEP",
                    "Step '" + stepKey + "' is not reachable from the START step."
                ));
            }
        }

        // 2. Reverse BFS from all END steps to verify at least one valid path reaches END and no dead-ends exist
        Set<String> canReachEnd = new HashSet<>();
        Queue<String> revQueue = new ArrayDeque<>();
        for (WorkflowStepDto step : stepByKey.values()) {
            if (step.stepType() == StepType.END) {
                canReachEnd.add(step.stepKey());
                revQueue.add(step.stepKey());
            }
        }
        while (!revQueue.isEmpty()) {
            String current = revQueue.poll();
            for (WorkflowTransitionDto t : incoming.getOrDefault(current, List.of())) {
                if (canReachEnd.add(t.fromStepKey())) {
                    revQueue.add(t.fromStepKey());
                }
            }
        }

        if (!canReachEnd.contains(startStep.stepKey())) {
            errors.add(new ValidationIssue(
                startStep.stepKey(), null, "NO_PATH_TO_END",
                "Workflow must have at least one valid path from START to an END step."
            ));
        }

        for (String reachableKey : reachableFromStart) {
            if (!canReachEnd.contains(reachableKey)) {
                errors.add(new ValidationIssue(
                    reachableKey, null, "DEAD_END_STEP",
                    "Step '" + reachableKey + "' has no path leading to an END step."
                ));
            }
        }

        // 3. Cycle detection using 3-color DFS (0=unvisited, 1=visiting, 2=visited)
        Map<String, Integer> visitState = new HashMap<>();
        for (String stepKey : stepByKey.keySet()) {
            if (visitState.getOrDefault(stepKey, 0) == 0) {
                if (hasCycle(stepKey, outgoing, visitState, errors)) {
                    break;
                }
            }
        }
    }

    private boolean hasCycle(
        String current,
        Map<String, List<WorkflowTransitionDto>> outgoing,
        Map<String, Integer> visitState,
        List<ValidationIssue> errors
    ) {
        visitState.put(current, 1);
        for (WorkflowTransitionDto t : outgoing.getOrDefault(current, List.of())) {
            String next = t.toStepKey();
            int nextState = visitState.getOrDefault(next, 0);
            if (nextState == 1) {
                errors.add(new ValidationIssue(
                    next, null, "CIRCULAR_LOOP_DETECTED",
                    "Circular transition loop detected involving step '" + next + "'."
                ));
                return true;
            }
            if (nextState == 0 && hasCycle(next, outgoing, visitState, errors)) {
                return true;
            }
        }
        visitState.put(current, 2);
        return false;
    }
}
