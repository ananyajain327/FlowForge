package com.flowforge.ai.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Deterministic development/test mock AI provider.
 * Always marks responses with mockMode=true and never claims to be a live LLM.
 */
@Component
@RequiredArgsConstructor
public class MockAiProviderClient implements AiProviderClient {

    private final ObjectMapper objectMapper;

    @Override
    public String getProviderName() {
        return "mock";
    }

    @Override
    public AiCompletionResult generate(AiCompletionRequest request) {
        String feature = request.featureType() == null ? "CHAT" : request.featureType().toUpperCase(Locale.ROOT);
        String prompt = request.userPrompt() == null ? "" : request.userPrompt().toLowerCase(Locale.ROOT);

        try {
            String content = switch (feature) {
                case "WORKFLOW_GENERATE" -> buildMockWorkflowJson(prompt);
                case "WORKFLOW_MODIFY" -> buildMockModificationJson(request.userPrompt());
                case "REQUEST_SUMMARY", "TASK_ASSIST" -> buildMockSummaryJson(feature, request.userPrompt());
                case "ANALYTICS_INSIGHTS" -> buildMockAnalyticsJson(request.userPrompt());
                case "WORKFLOW_EXPLAIN" -> buildMockExplanation(request.userPrompt());
                default -> "[Development Mock Mode] I am FlowForge AI Copilot running in local mock mode "
                    + "(configure AI_API_KEY for live Gemini/OpenAI responses). "
                    + "You can use Workflow Generator, Workflow Explainer, Request Summarizer, and Analytics Insights.";
            };
            return new AiCompletionResult(content, "mock", "mock-copilot-v1", null, null, null, true);
        } catch (Exception ex) {
            throw new AiProviderException("Mock provider serialization error: " + ex.getMessage(), ex, false);
        }
    }

    private String buildMockWorkflowJson(String lowerPrompt) throws Exception {
        boolean isLeave = lowerPrompt.contains("leave") || lowerPrompt.contains("student");
        String name = isLeave ? "Student Leave Approval" : "Purchase & Expense Approval";
        String category = isLeave ? "STUDENT_SERVICES" : "FINANCE";
        String desc = isLeave
            ? "Structured leave approval workflow with faculty mentor review and conditional HOD escalation."
            : "Structured approval workflow with manager review and conditional department head sign-off.";

        List<Map<String, Object>> fields = isLeave
            ? List.of(
                field("leaveStartDate", "Leave Start Date", "DATE", true, 0),
                field("leaveEndDate", "Leave End Date", "DATE", true, 1),
                field("leaveDuration", "Number of Days", "NUMBER", true, 2),
                field("reason", "Reason for Leave", "TEXTAREA", true, 3),
                field("supportingDocument", "Supporting Document Reference", "TEXT", false, 4)
            )
            : List.of(
                field("amount", "Requested Amount", "NUMBER", true, 0),
                field("justification", "Business Justification", "TEXTAREA", true, 1),
                field("neededBy", "Required By Date", "DATE", false, 2)
            );

        String condField = isLeave ? "leaveDuration" : "amount";
        String condVal = isLeave ? "3" : "10000";
        String firstApproverName = isLeave ? "Faculty Mentor Approval" : "Manager Approval";
        String secondApproverName = isLeave ? "HOD Approval" : "Finance Head Approval";

        List<Map<String, Object>> steps = List.of(
            step("start", "Start", "START", 0, null, null, null, 0, 100),
            step("step_1", firstApproverName, "APPROVAL", 1, "ROLE", "APPROVER", 24, 240, 100),
            step("cond_1", "Threshold Check", "CONDITION", 2, null, null, null, 480, 100),
            step("step_2", secondApproverName, "APPROVAL", 3, "ROLE", "MANAGER", 24, 720, 40),
            step("end", "Completed", "END", 4, null, null, null, 960, 100)
        );

        List<Map<String, Object>> transitions = List.of(
            transition("start", "step_1", "Submit Request", "NEXT", null, 0),
            transition("step_1", "cond_1", "Evaluate Threshold", "NEXT", null, 0),
            transition("cond_1", "step_2", "Requires Senior Approval", "CONDITION_TRUE",
                Map.of("logic", "AND", "rules", List.of(
                    Map.of("fieldKey", condField, "fieldType", "NUMBER", "operator", "GREATER_THAN", "value", condVal)
                )), 0),
            transition("cond_1", "end", "Standard Approval Complete", "CONDITION_FALSE", null, 1),
            transition("step_2", "end", "Final Approval Complete", "NEXT", null, 0)
        );

        Map<String, Object> workflow = new LinkedHashMap<>();
        workflow.put("name", name);
        workflow.put("code", null);
        workflow.put("description", desc);
        workflow.put("category", category);
        workflow.put("slaConfig", Map.of("defaultTargetHours", 48, "reminderBeforeHours", 12, "escalationEnabled", true));
        workflow.put("form", Map.of("title", name + " Form", "description", "Generated draft form", "fields", fields));
        workflow.put("steps", steps);
        workflow.put("transitions", transitions);

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("workflow", workflow);
        root.put("escalationSuggestions", List.of("Escalate to Department Manager if step exceeds 24 hours."));
        root.put("notificationSuggestions", List.of("Notify requester on submission, approval, rejection, and completion."));
        return objectMapper.writeValueAsString(root);
    }

    private String buildMockModificationJson(String prompt) throws Exception {
        Map<String, Object> workflow = objectMapper.readValue(buildMockWorkflowJson("leave"), Map.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> inner = (Map<String, Object>) workflow.get("workflow");
        String lower = prompt == null ? "" : prompt.toLowerCase(Locale.ROOT);
        List<String> changes = new java.util.ArrayList<>();

        @SuppressWarnings("unchecked")
        Map<String, Object> form = (Map<String, Object>) inner.get("form");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> fields = new java.util.ArrayList<>((List<Map<String, Object>>) form.get("fields"));

        if (lower.contains("attachment") || lower.contains("document")) {
            fields.add(field("attachmentUrl", "Attachment", "TEXT", false, fields.size()));
            changes.add("Added optional Attachment field to the request form.");
        }
        if (lower.contains("budget") || lower.contains("amount") || lower.contains("cost")) {
            fields.add(field("estimatedBudget", "Estimated Budget", "NUMBER", true, fields.size()));
            changes.add("Added required Estimated Budget (NUMBER) field to the request form.");
        }
        if (lower.contains("priority") || lower.contains("urgency")) {
            Map<String, Object> priorityField = field("priorityLevel", "Priority Level", "SELECT", true, fields.size());
            priorityField.put("options", List.of("LOW", "MEDIUM", "HIGH", "URGENT"));
            fields.add(priorityField);
            changes.add("Added required Priority Level selector field.");
        }
        form.put("fields", fields);

        if (lower.contains("sla") || lower.contains("hour") || lower.contains("deadline")) {
            int targetHours = 24;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,3})\\s*(h|hr|hrs|hour|hours)?").matcher(lower);
            if (m.find()) {
                int parsed = Integer.parseInt(m.group(1));
                if (parsed >= 1 && parsed <= 720) {
                    targetHours = parsed;
                }
            }
            inner.put("slaConfig", Map.of("defaultTargetHours", targetHours, "reminderBeforeHours", Math.max(1, targetHours / 4), "escalationEnabled", true));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> steps = (List<Map<String, Object>>) inner.get("steps");
            for (Map<String, Object> s : steps) {
                if ("APPROVAL".equals(s.get("stepType"))) {
                    s.put("slaTargetHours", targetHours);
                }
            }
            changes.add("Updated workflow & approval step SLA target to " + targetHours + " hours.");
        }

        if (lower.contains("director") || lower.contains("finance") || lower.contains("dean") || lower.contains("step")) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> steps = new java.util.ArrayList<>((List<Map<String, Object>>) inner.get("steps"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> transitions = new java.util.ArrayList<>((List<Map<String, Object>>) inner.get("transitions"));
            String stepLabel = lower.contains("finance") ? "Finance Review" : (lower.contains("dean") ? "Dean Approval" : "Director Approval");
            String roleName = lower.contains("admin") ? "ADMIN" : "MANAGER";
            int insertIdx = Math.max(1, steps.size() - 1);
            steps.add(insertIdx, step("step_extra", stepLabel, "APPROVAL", insertIdx, "ROLE", roleName, 24, 840, 100));
            steps.get(steps.size() - 1).put("stepOrder", steps.size() - 1);

            transitions.removeIf(t -> "step_2".equals(t.get("fromStepKey")) && "end".equals(t.get("toStepKey")));
            transitions.add(transition("step_2", "step_extra", "Escalate to " + stepLabel, "NEXT", null, 0));
            transitions.add(transition("step_extra", "end", "Final Approval Complete", "NEXT", null, 0));

            inner.put("steps", steps);
            inner.put("transitions", transitions);
            changes.add("Added '" + stepLabel + "' (" + roleName + ") approval step.");
        }

        if (changes.isEmpty()) {
            fields.add(field("reviewerNotes", "Additional Notes", "TEXTAREA", false, fields.size()));
            form.put("fields", fields);
            changes.add("Added optional Additional Notes field for requester clarification.");
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("workflow", inner);
        root.put("changesSummary", changes);
        return objectMapper.writeValueAsString(root);
    }

    private String buildMockSummaryJson(String feature, String prompt) throws Exception {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("summary", "[Mock AI Summary] Structured overview generated from the authorized request facts provided.");
        res.put("purpose", "Review and process the submitted FlowForge request based on factual fields.");
        res.put("facts", List.of("Request data and workflow stage retrieved from FlowForge database."));
        res.put("missingInformation", List.of("Verify supporting justification or optional fields if applicable."));
        res.put("potentialConcerns", List.of());
        res.put("suggestedQuestions", List.of("Can you confirm the business urgency or supporting details?"));
        res.put("requiredAction", "Human review required: approve, reject, or send back for corrections.");
        if ("TASK_ASSIST".equals(feature)) {
            res.put("decisionSupportSuggestion", "Suggestion (non-binding): Review completeness of required fields before deciding.");
        }
        return objectMapper.writeValueAsString(res);
    }

    private String buildMockAnalyticsJson(String prompt) throws Exception {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("executiveSummary", "[Mock AI Analytics Summary] Insights grounded strictly in your organization's aggregated Phase 11 metrics.");
        res.put("findings", List.of("Review SLA compliance, approval bottlenecks, and pending department workload from the live metrics context."));
        res.put("recommendations", List.of("Monitor steps with highest average waiting time and unassigned role-queue tasks."));
        return objectMapper.writeValueAsString(res);
    }

    private String buildMockExplanation(String prompt) {
        return "[Development Mock Mode] Workflow Explanation:\n"
            + "1. Start: Requester submits the structured form.\n"
            + "2. Approval Stages: Assigned approvers/roles review the request in configured sequence or parallel policy.\n"
            + "3. Conditional Routing: Transitions evaluate submitted numeric/text fields using safe FlowForge operators.\n"
            + "4. Completion & SLA: Deadlines and escalations track pending tasks until final human approval or rejection.";
    }

    private Map<String, Object> field(String key, String label, String type, boolean required, int order) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fieldKey", key);
        m.put("label", label);
        m.put("fieldType", type);
        m.put("required", required);
        m.put("displayOrder", order);
        return m;
    }

    private Map<String, Object> step(
        String key, String name, String type, int order,
        String assigneeType, String role, Integer deadlineHours, int x, int y
    ) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stepKey", key);
        m.put("name", name);
        m.put("stepType", type);
        m.put("stepOrder", order);
        m.put("assigneeType", assigneeType);
        m.put("assigneeRole", role);
        m.put("approvalPolicy", "APPROVAL".equals(type) ? "ANY_ONE" : null);
        m.put("approvalDeadlineHours", deadlineHours);
        m.put("allowReassignment", true);
        m.put("requireCommentsOnReject", true);
        m.put("positionX", x);
        m.put("positionY", y);
        return m;
    }

    private Map<String, Object> transition(
        String source, String target, String label, String routeType, Map<String, Object> conditionGroup, int priority
    ) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fromStepKey", source);
        m.put("toStepKey", target);
        m.put("label", label);
        m.put("routeType", routeType);
        m.put("conditionGroup", conditionGroup);
        m.put("priority", priority);
        return m;
    }
}
