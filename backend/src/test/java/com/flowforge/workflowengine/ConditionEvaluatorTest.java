package com.flowforge.workflowengine;

import com.flowforge.workflow.ConditionFieldType;
import com.flowforge.workflow.ConditionLogic;
import com.flowforge.workflow.ConditionOperator;
import com.flowforge.workflow.dto.ConditionGroupDto;
import com.flowforge.workflow.dto.ConditionRuleDto;
import com.flowforge.workflowengine.condition.ConditionEvaluator;
import com.flowforge.workflowengine.exception.ConditionEvaluationException;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConditionEvaluatorTest {

    private final ConditionEvaluator evaluator = new ConditionEvaluator();

    @Test
    void numberOperatorsEvaluateAccurately() {
        Map<String, Object> data = Map.of("amount", 25000);

        assertTrue(evalSingle("amount", ConditionFieldType.NUMBER, ConditionOperator.EQUALS, "25000", data));
        assertTrue(evalSingle("amount", ConditionFieldType.NUMBER, ConditionOperator.NOT_EQUALS, "10000", data));
        assertTrue(evalSingle("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "10000", data));
        assertFalse(evalSingle("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "25000", data));
        assertTrue(evalSingle("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN_OR_EQUAL, "25000", data));
        assertTrue(evalSingle("amount", ConditionFieldType.NUMBER, ConditionOperator.LESS_THAN, "50000", data));
        assertTrue(evalSingle("amount", ConditionFieldType.NUMBER, ConditionOperator.LESS_THAN_OR_EQUAL, "25000", data));
        assertTrue(evalSingle("amount", ConditionFieldType.NUMBER, ConditionOperator.CONTAINS, "500", data));
    }

    @Test
    void textAndDropdownOperatorsEvaluateCaseInsensitively() {
        Map<String, Object> data = Map.of("department", "Finance", "notes", "Urgent laptop purchase");

        assertTrue(evalSingle("department", ConditionFieldType.DROPDOWN, ConditionOperator.EQUALS, "finance", data));
        assertTrue(evalSingle("department", ConditionFieldType.DROPDOWN, ConditionOperator.NOT_EQUALS, "HR", data));
        assertTrue(evalSingle("notes", ConditionFieldType.TEXT, ConditionOperator.CONTAINS, "LAPTOP", data));
        assertFalse(evalSingle("notes", ConditionFieldType.TEXT, ConditionOperator.CONTAINS, "travel", data));
    }

    @Test
    void booleanOperatorsEvaluateCorrectly() {
        Map<String, Object> data = Map.of("urgent", true, "confirmed", "yes");

        assertTrue(evalSingle("urgent", ConditionFieldType.BOOLEAN, ConditionOperator.EQUALS, "true", data));
        assertTrue(evalSingle("urgent", ConditionFieldType.BOOLEAN, ConditionOperator.NOT_EQUALS, "false", data));
        assertTrue(evalSingle("confirmed", ConditionFieldType.BOOLEAN, ConditionOperator.EQUALS, "true", data));
        assertThrows(
            ConditionEvaluationException.class,
            () -> evalSingle("urgent", ConditionFieldType.BOOLEAN, ConditionOperator.GREATER_THAN, "true", data)
        );
    }

    @Test
    void dateOperatorsEvaluateIsoDates() {
        Map<String, Object> data = Map.of("startDate", "2026-06-15");

        assertTrue(evalSingle("startDate", ConditionFieldType.DATE, ConditionOperator.EQUALS, "2026-06-15", data));
        assertTrue(evalSingle("startDate", ConditionFieldType.DATE, ConditionOperator.NOT_EQUALS, "2026-06-16", data));
        assertTrue(evalSingle("startDate", ConditionFieldType.DATE, ConditionOperator.GREATER_THAN, "2026-06-01", data));
        assertTrue(evalSingle("startDate", ConditionFieldType.DATE, ConditionOperator.LESS_THAN, "2026-07-01", data));
        assertTrue(evalSingle("startDate", ConditionFieldType.DATE, ConditionOperator.GREATER_THAN_OR_EQUAL, "2026-06-15", data));
        assertTrue(evalSingle("startDate", ConditionFieldType.DATE, ConditionOperator.LESS_THAN_OR_EQUAL, "2026-06-15", data));
    }

    @Test
    void nullAndEmptyOperatorsHandleMissingValuesSafely() {
        Map<String, Object> data = new HashMap<>();
        data.put("blankField", "   ");
        data.put("presentField", "Hello");

        assertTrue(evalSingle("missingField", ConditionFieldType.TEXT, ConditionOperator.IS_EMPTY, null, data));
        assertTrue(evalSingle("blankField", ConditionFieldType.TEXT, ConditionOperator.IS_EMPTY, null, data));
        assertFalse(evalSingle("presentField", ConditionFieldType.TEXT, ConditionOperator.IS_EMPTY, null, data));
        assertTrue(evalSingle("presentField", ConditionFieldType.TEXT, ConditionOperator.IS_NOT_EMPTY, null, data));
        assertFalse(evalSingle("missingField", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "10", data));
    }

    @Test
    void andOrGroupsCombineMultipleRules() {
        Map<String, Object> data = Map.of("amount", 15000, "category", "IT");

        ConditionGroupDto andMatch = new ConditionGroupDto(
            ConditionLogic.AND,
            List.of(
                new ConditionRuleDto("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "10000"),
                new ConditionRuleDto("category", ConditionFieldType.DROPDOWN, ConditionOperator.EQUALS, "IT")
            )
        );
        assertTrue(evaluator.evaluate(andMatch, data));

        ConditionGroupDto andFail = new ConditionGroupDto(
            ConditionLogic.AND,
            List.of(
                new ConditionRuleDto("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "10000"),
                new ConditionRuleDto("category", ConditionFieldType.DROPDOWN, ConditionOperator.EQUALS, "HR")
            )
        );
        assertFalse(evaluator.evaluate(andFail, data));

        ConditionGroupDto orMatch = new ConditionGroupDto(
            ConditionLogic.OR,
            List.of(
                new ConditionRuleDto("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "50000"),
                new ConditionRuleDto("category", ConditionFieldType.DROPDOWN, ConditionOperator.EQUALS, "IT")
            )
        );
        assertTrue(evaluator.evaluate(orMatch, data));
    }

    @Test
    void invalidConfiguredValueThrowsConditionEvaluationException() {
        Map<String, Object> data = Map.of("amount", 100);
        assertThrows(
            ConditionEvaluationException.class,
            () -> evalSingle("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "not-a-number", data)
        );
    }

    private boolean evalSingle(
        String fieldKey,
        ConditionFieldType type,
        ConditionOperator op,
        String expected,
        Map<String, Object> data
    ) {
        return evaluator.evaluate(
            new ConditionGroupDto(ConditionLogic.AND, List.of(new ConditionRuleDto(fieldKey, type, op, expected))),
            data
        );
    }
}
