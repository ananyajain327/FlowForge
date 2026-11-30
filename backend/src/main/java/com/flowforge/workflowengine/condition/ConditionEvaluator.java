package com.flowforge.workflowengine.condition;

import com.flowforge.workflow.ConditionFieldType;
import com.flowforge.workflow.ConditionLogic;
import com.flowforge.workflow.ConditionOperator;
import com.flowforge.workflow.dto.ConditionGroupDto;
import com.flowforge.workflow.dto.ConditionRuleDto;
import com.flowforge.workflowengine.exception.ConditionEvaluationException;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java condition evaluator — no scripting, no SQL, no arbitrary code execution.
 * Evaluates structured {@link ConditionGroupDto} against a form-data map.
 */
@Component
public class ConditionEvaluator {

    /**
     * Evaluate a condition group against the submitted form data.
     *
     * @param group    The structured condition group (AND/OR + rules list).
     * @param formData Key-value map of submitted form field values.
     * @return {@code true} if the condition is satisfied, {@code false} otherwise.
     */
    public boolean evaluate(ConditionGroupDto group, Map<String, Object> formData) {
        if (group == null || group.rules() == null || group.rules().isEmpty()) {
            return true; // no conditions → always passes
        }

        List<ConditionRuleDto> rules = group.rules();
        ConditionLogic logic = group.logic() == null ? ConditionLogic.AND : group.logic();

        if (logic == ConditionLogic.OR) {
            for (ConditionRuleDto rule : rules) {
                if (evaluateRule(rule, formData)) {
                    return true;
                }
            }
            return false;
        } else {
            // AND (default)
            for (ConditionRuleDto rule : rules) {
                if (!evaluateRule(rule, formData)) {
                    return false;
                }
            }
            return true;
        }
    }

    private boolean evaluateRule(ConditionRuleDto rule, Map<String, Object> formData) {
        if (rule == null || rule.fieldKey() == null) {
            return false;
        }

        Object rawValue = formData.get(rule.fieldKey());
        ConditionOperator operator = rule.operator();

        if (operator == null) {
            throw new ConditionEvaluationException(
                "Null operator in condition rule for field: " + rule.fieldKey());
        }

        // NULL-safe operators that work regardless of field presence
        if (operator == ConditionOperator.IS_EMPTY) {
            return rawValue == null || rawValue.toString().isBlank();
        }
        if (operator == ConditionOperator.IS_NOT_EMPTY) {
            return rawValue != null && !rawValue.toString().isBlank();
        }

        // For all other operators, null/empty field → false
        if (rawValue == null) {
            return false;
        }

        String configuredValue = rule.value();
        ConditionFieldType fieldType = rule.fieldType() == null
            ? ConditionFieldType.TEXT : rule.fieldType();

        return switch (fieldType) {
            case NUMBER  -> evaluateNumber(operator, rawValue, configuredValue, rule.fieldKey());
            case BOOLEAN -> evaluateBoolean(operator, rawValue, configuredValue, rule.fieldKey());
            case DATE    -> evaluateDate(operator, rawValue, configuredValue, rule.fieldKey());
            case TEXT, DROPDOWN -> evaluateText(operator, rawValue, configuredValue, rule.fieldKey());
        };
    }

    // -------------------------------------------------------------------------
    // Type-specific comparators
    // -------------------------------------------------------------------------

    private boolean evaluateNumber(
        ConditionOperator op, Object rawValue, String configuredValue, String fieldKey
    ) {
        double left;
        try {
            left = Double.parseDouble(rawValue.toString().trim());
        } catch (NumberFormatException ex) {
            return false; // actual value is not numeric → condition fails silently
        }

        double right;
        try {
            right = Double.parseDouble(configuredValue == null ? "" : configuredValue.trim());
        } catch (NumberFormatException ex) {
            throw new ConditionEvaluationException(
                "Configured condition value for field '" + fieldKey + "' is not a valid number: " + configuredValue);
        }

        return switch (op) {
            case EQUALS                -> Double.compare(left, right) == 0;
            case NOT_EQUALS            -> Double.compare(left, right) != 0;
            case GREATER_THAN          -> left > right;
            case LESS_THAN             -> left < right;
            case GREATER_THAN_OR_EQUAL -> left >= right;
            case LESS_THAN_OR_EQUAL    -> left <= right;
            case CONTAINS              -> rawValue.toString().contains(configuredValue == null ? "" : configuredValue);
            default                    -> throw unsupported(op, fieldKey);
        };
    }

    private boolean evaluateText(
        ConditionOperator op, Object rawValue, String configuredValue, String fieldKey
    ) {
        String left  = rawValue.toString();
        String right = configuredValue == null ? "" : configuredValue;

        return switch (op) {
            case EQUALS                -> left.equalsIgnoreCase(right);
            case NOT_EQUALS            -> !left.equalsIgnoreCase(right);
            case CONTAINS              -> left.toLowerCase().contains(right.toLowerCase());
            case GREATER_THAN          -> left.compareToIgnoreCase(right) > 0;
            case LESS_THAN             -> left.compareToIgnoreCase(right) < 0;
            case GREATER_THAN_OR_EQUAL -> left.compareToIgnoreCase(right) >= 0;
            case LESS_THAN_OR_EQUAL    -> left.compareToIgnoreCase(right) <= 0;
            default                    -> throw unsupported(op, fieldKey);
        };
    }

    private boolean evaluateBoolean(
        ConditionOperator op, Object rawValue, String configuredValue, String fieldKey
    ) {
        boolean left  = parseBoolean(rawValue.toString());
        boolean right = parseBoolean(configuredValue == null ? "false" : configuredValue);

        return switch (op) {
            case EQUALS     -> left == right;
            case NOT_EQUALS -> left != right;
            default         -> throw unsupported(op, fieldKey);
        };
    }

    private boolean evaluateDate(
        ConditionOperator op, Object rawValue, String configuredValue, String fieldKey
    ) {
        LocalDate left;
        try {
            left = LocalDate.parse(rawValue.toString().trim());
        } catch (DateTimeParseException ex) {
            return false;
        }

        LocalDate right;
        try {
            right = LocalDate.parse(configuredValue == null ? "" : configuredValue.trim());
        } catch (DateTimeParseException ex) {
            throw new ConditionEvaluationException(
                "Configured date value for field '" + fieldKey + "' is not a valid ISO date: " + configuredValue);
        }

        return switch (op) {
            case EQUALS                -> left.isEqual(right);
            case NOT_EQUALS            -> !left.isEqual(right);
            case GREATER_THAN          -> left.isAfter(right);
            case LESS_THAN             -> left.isBefore(right);
            case GREATER_THAN_OR_EQUAL -> !left.isBefore(right);
            case LESS_THAN_OR_EQUAL    -> !left.isAfter(right);
            default                    -> throw unsupported(op, fieldKey);
        };
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private boolean parseBoolean(String s) {
        return "true".equalsIgnoreCase(s) || "1".equals(s) || "yes".equalsIgnoreCase(s);
    }

    private ConditionEvaluationException unsupported(ConditionOperator op, String fieldKey) {
        return new ConditionEvaluationException(
            "Unsupported operator '" + op + "' for field '" + fieldKey + "'");
    }
}
