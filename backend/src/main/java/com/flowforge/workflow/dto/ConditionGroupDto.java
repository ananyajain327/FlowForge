package com.flowforge.workflow.dto;

import com.flowforge.workflow.ConditionLogic;
import jakarta.validation.Valid;

import java.util.List;

public record ConditionGroupDto(
    ConditionLogic logic,
    @Valid List<ConditionRuleDto> rules
) {
    public ConditionGroupDto {
        logic = logic == null ? ConditionLogic.AND : logic;
        rules = rules == null ? List.of() : List.copyOf(rules);
    }
}
