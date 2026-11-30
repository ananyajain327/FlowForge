package com.flowforge.workflowengine.transition;

import com.flowforge.workflow.WorkflowJsonMapper;
import com.flowforge.workflow.dto.ConditionGroupDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Adapts {@link WorkflowJsonMapper} to the {@link TransitionResolver.WorkflowJsonMapperBridge}
 * interface, keeping the execution engine decoupled from the workflow package mapper bean.
 */
@Component
@RequiredArgsConstructor
public class WorkflowJsonMapperBridgeImpl implements TransitionResolver.WorkflowJsonMapperBridge {

    private final WorkflowJsonMapper workflowJsonMapper;

    @Override
    public ConditionGroupDto readConditionGroup(String json) {
        return workflowJsonMapper.readConditionGroup(json);
    }
}
