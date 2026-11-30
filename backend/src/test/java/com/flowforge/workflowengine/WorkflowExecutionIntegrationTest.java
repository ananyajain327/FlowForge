package com.flowforge.workflowengine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.common.util.NullSafe;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.ApprovalPolicy;
import com.flowforge.workflow.AssigneeType;
import com.flowforge.workflow.ConditionFieldType;
import com.flowforge.workflow.ConditionLogic;
import com.flowforge.workflow.ConditionOperator;
import com.flowforge.workflow.FormFieldType;
import com.flowforge.workflow.StepType;
import com.flowforge.workflow.TransitionRouteType;
import com.flowforge.workflow.Workflow;
import com.flowforge.workflow.WorkflowRepository;
import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflow.WorkflowStepRepository;
import com.flowforge.workflow.WorkflowTransition;
import com.flowforge.workflow.WorkflowTransitionRepository;
import com.flowforge.workflow.WorkflowVersion;
import com.flowforge.workflow.WorkflowVersionRepository;
import com.flowforge.workflow.dto.ConditionGroupDto;
import com.flowforge.workflow.dto.ConditionRuleDto;
import com.flowforge.workflow.dto.FormDefinitionDto;
import com.flowforge.workflow.dto.FormFieldDto;
import com.flowforge.workflow.dto.SlaConfigDto;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowStepDto;
import com.flowforge.workflow.dto.WorkflowTransitionDto;
import com.flowforge.workflowengine.dto.CancelInstanceRequest;
import com.flowforge.workflowengine.dto.StartWorkflowRequest;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class WorkflowExecutionIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private WorkflowRepository workflowRepository;
    @Autowired private WorkflowVersionRepository workflowVersionRepository;
    @Autowired private WorkflowStepRepository workflowStepRepository;
    @Autowired private WorkflowTransitionRepository workflowTransitionRepository;

    private Organization acmeOrg;
    private Organization betaOrg;

    private String acmeAdminToken;
    private String acmeManagerToken;
    private String acmeRequesterToken;
    private String betaAdminToken;

    @BeforeEach
    void setUp() throws Exception {
        acmeOrg = createOrganization("Acme Corp Exec", "acme-phase6");
        betaOrg = createOrganization("Beta Corp Exec", "beta-phase6");

        createUser(acmeOrg, "Acme Admin", "admin@acme-p6.test", RoleName.ADMIN);
        createUser(acmeOrg, "Acme Manager", "manager@acme-p6.test", RoleName.MANAGER);
        createUser(acmeOrg, "Acme Requester", "requester@acme-p6.test", RoleName.REQUESTER);
        createUser(betaOrg, "Beta Admin", "admin@beta-p6.test", RoleName.ADMIN);

        acmeAdminToken = login("admin@acme-p6.test");
        acmeManagerToken = login("manager@acme-p6.test");
        acmeRequesterToken = login("requester@acme-p6.test");
        betaAdminToken = login("admin@beta-p6.test");
    }

    @Test
    void startPublishedWorkflowPausesAtApprovalAndRecordsHistory() throws Exception {
        UUID wfId = createAndPublishApprovalWorkflow(acmeAdminToken, "Purchase Request", "Procurement");

        StartWorkflowRequest startReq = new StartWorkflowRequest(
            wfId,
            Map.of("amount", 15000, "reason", "New workstation monitor"),
            "idem-key-001"
        );

        MvcResult started = mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(startReq)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.workflowId").value(wfId.toString()))
            .andExpect(jsonPath("$.data.versionNumber").value(1))
            .andExpect(jsonPath("$.data.status").value("WAITING_FOR_APPROVAL"))
            .andExpect(jsonPath("$.data.currentStepKey").value("finance_approval"))
            .andExpect(jsonPath("$.data.formData.amount").value(15000))
            .andReturn();

        UUID instanceId = extractId(started);

        mockMvc.perform(get("/api/v1/workflow-instances/" + instanceId)
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("WAITING_FOR_APPROVAL"))
            .andExpect(jsonPath("$.data.currentStepName").value("Finance Approval"));

        mockMvc.perform(get("/api/v1/workflow-instances/" + instanceId + "/current-step")
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.stepKey").value("finance_approval"))
            .andExpect(jsonPath("$.data.stepType").value("APPROVAL"));

        mockMvc.perform(get("/api/v1/workflow-instances/" + instanceId + "/history")
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[*].eventType", nnHasItem("WORKFLOW_STARTED")))
            .andExpect(jsonPath("$.data[*].eventType", nnHasItem("CONDITION_EVALUATED")))
            .andExpect(jsonPath("$.data[*].eventType", nnHasItem("APPROVAL_REQUIRED")));
    }

    @Test
    void conditionRoutesLowAmountToDirectEndAndCompletes() throws Exception {
        UUID wfId = createAndPublishApprovalWorkflow(acmeAdminToken, "Purchase Routing", "Procurement");

        StartWorkflowRequest startReq = new StartWorkflowRequest(
            wfId,
            Map.of("amount", 2500, "reason", "Mouse pad"),
            null
        );

        MvcResult result = mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(startReq)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"))
            .andExpect(jsonPath("$.data.currentStepKey").value("end"))
            .andExpect(jsonPath("$.data.completedAt").exists())
            .andReturn();

        UUID instanceId = extractId(result);

        // Cannot cancel a COMPLETED instance
        mockMvc.perform(post("/api/v1/workflow-instances/" + instanceId + "/cancel")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CancelInstanceRequest("Too late"))))
            .andExpect(status().isBadRequest());
    }

    @Test
    void unpublishedDraftAndInvalidFormDataAreRejected() throws Exception {
        // Create draft without publishing
        WorkflowRequest draftReq = new WorkflowRequest(
            "Draft Only Flow",
            null,
            "Draft only",
            "HR",
            new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(null, "Draft Form", null, List.of(
                field("days", "Days", FormFieldType.NUMBER, true)
            )),
            List.of(
                simpleStep("start", "Start", StepType.START, 0, 0),
                simpleStep("end", "End", StepType.END, 1, 120)
            ),
            List.of(
                transition("start", "end", "Done", TransitionRouteType.NEXT, null, 0)
            )
        );

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(draftReq)))
            .andExpect(status().isCreated())
            .andReturn();

        UUID draftWfId = extractId(created);

        // Starting draft fails with 400
        mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new StartWorkflowRequest(draftWfId, Map.of("days", 2), null))))
            .andExpect(status().isBadRequest());

        // Publish workflow, then test missing required form field -> 400
        mockMvc.perform(post("/api/v1/workflows/" + draftWfId + "/publish")
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new StartWorkflowRequest(draftWfId, Map.of(), null))))
            .andExpect(status().isBadRequest());

        // Invalid number format -> 400
        mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new StartWorkflowRequest(draftWfId, Map.of("days", "abc"), null))))
            .andExpect(status().isBadRequest());
    }

    @Test
    void idempotencyKeyPreventsDuplicateInstances() throws Exception {
        UUID wfId = createAndPublishApprovalWorkflow(acmeAdminToken, "Idempotent Flow", "Finance");
        StartWorkflowRequest req = new StartWorkflowRequest(
            wfId,
            Map.of("amount", 12000, "reason", "Audit"),
            "unique-idem-123"
        );

        mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(req)))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(req)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("WORKFLOW_INSTANCE_CONFLICT"));
    }

    @Test
    void cancellationPermissionsAndCrossOrgIsolationAreEnforced() throws Exception {
        UUID wfId = createAndPublishApprovalWorkflow(acmeAdminToken, "Cancel Flow", "Operations");

        MvcResult started = mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new StartWorkflowRequest(wfId, Map.of("amount", 20000, "reason", "Server"), null))))
            .andExpect(status().isCreated())
            .andReturn();

        UUID instanceId = extractId(started);

        // Manager (not initiator, not ADMIN) cannot cancel -> 403
        mockMvc.perform(post("/api/v1/workflow-instances/" + instanceId + "/cancel")
                .header("Authorization", "Bearer " + acmeManagerToken)
                .contentType(jsonMediaType())
                .content(toJson(new CancelInstanceRequest("Manager attempt"))))
            .andExpect(status().isForbidden());

        // Cross-org admin cannot see or start -> 404
        mockMvc.perform(get("/api/v1/workflow-instances/" + instanceId)
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + betaAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(new StartWorkflowRequest(wfId, Map.of("amount", 20000, "reason", "Cross"), null))))
            .andExpect(status().isNotFound());

        // Initiator can cancel -> 200 CANCELLED
        mockMvc.perform(post("/api/v1/workflow-instances/" + instanceId + "/cancel")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CancelInstanceRequest("No longer needed"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELLED"))
            .andExpect(jsonPath("$.data.completedAt").exists());
    }

    @Test
    void listingAndVersionImmutabilityWorkAsExpected() throws Exception {
        UUID wfId = createAndPublishApprovalWorkflow(acmeAdminToken, "Versioned Flow", "IT");

        MvcResult v1Instance = mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new StartWorkflowRequest(wfId, Map.of("amount", 15000, "reason", "Laptop"), null))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.versionNumber").value(1))
            .andReturn();
        UUID v1InstanceId = extractId(v1Instance);

        // Admin edits workflow (creates v2 draft) and publishes v2
        WorkflowRequest v2Req = new WorkflowRequest(
            "Versioned Flow v2",
            null,
            "Updated",
            "IT",
            new SlaConfigDto(12, 2, true),
            new FormDefinitionDto(null, "Request Form", null, List.of(
                field("amount", "Amount", FormFieldType.NUMBER, true),
                field("reason", "Reason", FormFieldType.TEXT, true)
            )),
            List.of(
                simpleStep("start", "Start", StepType.START, 0, 0),
                simpleStep("end", "End", StepType.END, 1, 120)
            ),
            List.of(
                transition("start", "end", "Direct", TransitionRouteType.NEXT, null, 0)
            )
        );

        mockMvc.perform(put("/api/v1/workflows/" + wfId)
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(v2Req)))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk());

        // v1 instance remains pinned to versionNumber 1
        mockMvc.perform(get("/api/v1/workflow-instances/" + v1InstanceId)
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.versionNumber").value(1));

        // List endpoint + workflow-scoped instances endpoint
        mockMvc.perform(get("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .param("status", "WAITING_FOR_APPROVAL"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", nnHasSize(1)));

        mockMvc.perform(get("/api/v1/workflows/" + wfId + "/instances")
                .header("Authorization", "Bearer " + acmeManagerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", nnHasSize(1)));
    }

    @Test
    void maxAutoTransitionsExceededFailsSafely() throws Exception {
        // Create a workflow and manually insert a condition->condition loop at DB level
        // to verify the execution engine's runtime loop protection independently of builder validation.
        UUID wfId = createAndPublishApprovalWorkflow(acmeAdminToken, "Loop Guard Flow", "IT");
        Workflow wf = workflowRepository.findById(NullSafe.uuid(wfId)).orElseThrow();
        WorkflowVersion ver = workflowVersionRepository
            .findByWorkflowIdAndVersionNumber(wf.getId(), wf.getPublishedVersionNumber())
            .orElseThrow();

        List<WorkflowStep> steps = workflowStepRepository.findByWorkflowVersionIdWithAssignees(ver.getId());
        WorkflowStep condStep = steps.stream()
            .filter(s -> s.getStepType() == StepType.CONDITION)
            .findFirst()
            .orElseThrow();

        // Replace outgoing transitions of condStep with a self-loop
        List<WorkflowTransition> existing = workflowTransitionRepository.findByWorkflowVersionIdWithSteps(ver.getId());
        for (WorkflowTransition t : existing) {
            if (t.getFromStep().getId().equals(condStep.getId())) {
                t.setToStep(condStep);
                workflowTransitionRepository.save(t);
            }
        }

        mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new StartWorkflowRequest(wfId, Map.of("amount", 20000, "reason", "Loop test"), null))))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.errorCode").value("MAX_TRANSITIONS_EXCEEDED"));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private UUID createAndPublishApprovalWorkflow(String adminToken, String name, String category) throws Exception {
        ConditionGroupDto highAmount = new ConditionGroupDto(
            ConditionLogic.AND,
            List.of(new ConditionRuleDto("amount", ConditionFieldType.NUMBER, ConditionOperator.GREATER_THAN, "10000"))
        );

        WorkflowRequest request = new WorkflowRequest(
            name,
            null,
            "Automated test workflow",
            category,
            new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(
                null,
                "Request Form",
                "Provide request details",
                List.of(
                    field("amount", "Amount", FormFieldType.NUMBER, true),
                    field("reason", "Reason", FormFieldType.TEXT, true)
                )
            ),
            List.of(
                simpleStep("start", "Start", StepType.START, 0, 0),
                simpleStep("check_amount", "Check Amount", StepType.CONDITION, 1, 100),
                new WorkflowStepDto(null, "finance_approval", "Finance Approval", null, StepType.APPROVAL, 2,
                    AssigneeType.ROLE, RoleName.MANAGER, null, null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 200),
                simpleStep("end", "Completed", StepType.END, 3, 300)
            ),
            List.of(
                transition("start", "check_amount", "Evaluate", TransitionRouteType.NEXT, null, 0),
                transition("check_amount", "finance_approval", "> 10000", TransitionRouteType.CONDITION_TRUE, highAmount, 0),
                transition("check_amount", "end", "<= 10000", TransitionRouteType.CONDITION_FALSE, null, 1),
                transition("finance_approval", "end", "Approved", TransitionRouteType.NEXT, null, 0)
            )
        );

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(request)))
            .andExpect(status().isCreated())
            .andReturn();

        UUID wfId = extractId(created);

        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());

        return wfId;
    }

    private Organization createOrganization(String name, String slug) {
        Organization org = new Organization();
        org.setName(name);
        org.setSlug(slug);
        org.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.save(org);
    }

    private User createUser(Organization org, String fullName, String email, RoleName roleName) {
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User user = new User();
        user.setOrganization(org);
        user.setFullName(fullName);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        user.setActive(true);
        user.setRoles(Set.of(role));
        return userRepository.save(user);
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(jsonMediaType())
                .content(toJson(Map.of("email", email, "password", TEST_PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("data").path("accessToken").asText();
    }

    private static FormFieldDto field(String key, String label, FormFieldType type, boolean required) {
        return new FormFieldDto(null, key, label, type, null, null, null, required, List.of(), null, 0);
    }

    private static WorkflowStepDto simpleStep(String key, String name, StepType type, int order, int posY) {
        return new WorkflowStepDto(
            null, key, name, null, type, order, null, null, null, null, null, null, true, true, null, 0, posY
        );
    }

    private static WorkflowTransitionDto transition(
        String from, String to, String label, TransitionRouteType routeType, ConditionGroupDto cond, int priority
    ) {
        return new WorkflowTransitionDto(null, from, to, label, routeType, cond, priority);
    }

    private UUID extractId(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(root.path("data").path("id").asText());
    }

    @SuppressWarnings("null")
    private @NonNull MediaType jsonMediaType() {
        return MediaType.APPLICATION_JSON;
    }

    @SuppressWarnings("null")
    private @NonNull String toJson(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private static @NonNull Matcher<Collection<?>> nnHasSize(int size) {
        return Objects.requireNonNull(hasSize(size));
    }

    @NonNull
    private static <T> Matcher<Iterable<? super T>> nnHasItem(T item) {
        return Objects.requireNonNull(hasItem(item));
    }
}
