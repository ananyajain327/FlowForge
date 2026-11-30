package com.flowforge.workflow.dto;

import com.flowforge.workflow.ConditionFieldType;
import com.flowforge.workflow.ConditionOperator;

public record ConditionRuleDto(
    String fieldKey,
    ConditionFieldType fieldType,
    ConditionOperator operator,
    String value
) {
    public ConditionRuleDto {
        fieldKey = fieldKey == null ? null : fieldKey.trim();
        value = value == null ? null : value.trim();
    }
}
