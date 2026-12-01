package com.flowforge.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.workflow.WorkflowValidationService;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowValidationResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AiWorkflowValidationService {

    private static final Pattern UNSAFE_CONTENT_PATTERN = Pattern.compile(
        "(?i)(<script|javascript:|eval\\s*\\(|new\\s+function|drop\\s+table|delete\\s+from|exec\\s*\\()"
    );

    private final ObjectMapper objectMapper;
    private final WorkflowValidationService workflowValidationService;

    public record ParsedWorkflowOutput(
        WorkflowRequest workflow,
        List<String> escalationSuggestions,
        List<String> notificationSuggestions,
        List<String> changesSummary
    ) {
    }

    public ParsedWorkflowOutput parseAndValidate(UUID organizationId, String rawAiJson) {
        String cleaned = stripMarkdownFences(rawAiJson);
        if (UNSAFE_CONTENT_PATTERN.matcher(cleaned).find()) {
            throw new BadRequestException("AI output contained unsafe script or SQL-like content and was rejected.");
        }

        try {
            JsonNode root = objectMapper.readTree(cleaned);
            JsonNode wfNode = root.has("workflow") ? root.get("workflow") : root;
            if (wfNode == null || wfNode.isNull() || !wfNode.isObject()) {
                throw new BadRequestException("AI output did not contain a valid workflow JSON object.");
            }
            WorkflowRequest workflow = objectMapper.treeToValue(wfNode, WorkflowRequest.class);
            if (workflow.name() == null || workflow.name().isBlank()) {
                throw new BadRequestException("AI-generated workflow is missing a workflow name.");
            }
            if (workflow.category() == null || workflow.category().isBlank()) {
                workflow = new WorkflowRequest(
                    workflow.name(), workflow.code(), workflow.description(), "GENERAL",
                    workflow.slaConfig(), workflow.form(), workflow.steps(), workflow.transitions()
                );
            }

            List<String> escalations = readStringList(root.get("escalationSuggestions"));
            List<String> notifications = readStringList(root.get("notificationSuggestions"));
            List<String> changes = readStringList(root.get("changesSummary"));

            return new ParsedWorkflowOutput(workflow, escalations, notifications, changes);
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BadRequestException("Failed to parse structured AI workflow output: " + ex.getMessage());
        }
    }

    public WorkflowValidationResponse validate(UUID organizationId, WorkflowRequest request) {
        if (request == null) {
            throw new BadRequestException("Workflow draft is required for validation");
        }
        String serialized;
        try {
            serialized = objectMapper.writeValueAsString(request);
        } catch (Exception ex) {
            throw new BadRequestException("Invalid workflow draft structure");
        }
        if (UNSAFE_CONTENT_PATTERN.matcher(serialized).find()) {
            throw new BadRequestException("Workflow draft contains unsafe script or SQL-like expressions.");
        }
        return workflowValidationService.validate(
            organizationId,
            request.name(),
            request.slaConfig(),
            request.form(),
            request.steps(),
            request.transitions()
        );
    }

    private String stripMarkdownFences(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline > 0) {
                trimmed = trimmed.substring(firstNewline + 1);
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
    }

    private List<String> readStringList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> items = new ArrayList<>();
        for (JsonNode el : node) {
            if (el.isTextual() && !el.asText().isBlank()) {
                items.add(el.asText().trim());
            }
        }
        return items;
    }
}
