package com.flowforge.workflow;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.workflow.dto.ConditionGroupDto;
import com.flowforge.workflow.dto.FieldValidationDto;
import com.flowforge.workflow.dto.SlaConfigDto;
import com.flowforge.workflow.dto.WorkflowRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class WorkflowJsonMapper {

    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final ObjectMapper objectMapper;

    public String writeJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new BadRequestException("Invalid structured workflow configuration JSON");
        }
    }

    public SlaConfigDto readSlaConfig(String json) {
        return readObject(json, SlaConfigDto.class);
    }

    public ConditionGroupDto readConditionGroup(String json) {
        return readObject(json, ConditionGroupDto.class);
    }

    public FieldValidationDto readFieldValidation(String json) {
        return readObject(json, FieldValidationDto.class);
    }

    public WorkflowRequest readWorkflowRequest(String json) {
        return readObject(json, WorkflowRequest.class);
    }

    public List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST_TYPE);
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }

    public Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, MAP_TYPE);
        } catch (JsonProcessingException ex) {
            return Map.of();
        }
    }

    private <T> T readObject(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Corrupted stored workflow configuration for " + type.getSimpleName(), ex);
        }
    }
}
