package com.flowforge.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.request.dto.CancelRequestDto;
import com.flowforge.request.dto.CommentRequestDto;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.request.dto.UpdateRequestDto;
import com.flowforge.task.TaskStatus;
import com.flowforge.task.dto.AssignTaskRequest;
import com.flowforge.task.dto.UpdateTaskStatusRequest;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.ApprovalPolicy;
import com.flowforge.workflow.AssigneeType;
import com.flowforge.workflow.FormFieldType;
import com.flowforge.workflow.StepType;
import com.flowforge.workflow.TransitionRouteType;
import com.flowforge.workflow.dto.FormDefinitionDto;
import com.flowforge.workflow.dto.FormFieldDto;
import com.flowforge.workflow.dto.SlaConfigDto;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowStepDto;
import com.flowforge.workflow.dto.WorkflowTransitionDto;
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

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RequestAndTaskIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private Organization acmeOrg;
    private Organization betaOrg;
    private Department engDept;

    private User acmeManager;
    private User acmeApprover;
    private User acmeInactiveUser;
    private User betaAdmin;

    private String acmeAdminToken;
    private String acmeManagerToken;
    private String acmeApproverToken;
    private String acmeRequesterToken;
    private String betaAdminToken;

    @BeforeEach
    void setUp() throws Exception {
        acmeOrg = createOrganization("Acme Phase7", "acme-phase7");
        betaOrg = createOrganization("Beta Phase7", "beta-phase7");

        engDept = new Department();
        engDept.setOrganization(acmeOrg);
        engDept.setName("Engineering");
        engDept.setCode("ENG");
        engDept.setStatus(DepartmentStatus.ACTIVE);
        engDept = departmentRepository.save(Objects.requireNonNull(engDept));

        createUser(acmeOrg, engDept, "Acme Admin", "admin@acme-p7.test", RoleName.ADMIN, true);
        acmeManager = createUser(acmeOrg, engDept, "Acme Manager", "manager@acme-p7.test", RoleName.MANAGER, true);
        engDept.setManager(acmeManager);
        departmentRepository.save(Objects.requireNonNull(engDept));

        acmeApprover = createUser(acmeOrg, engDept, "Acme Approver", "approver@acme-p7.test", RoleName.APPROVER, true);
        createUser(acmeOrg, engDept, "Acme Requester", "requester@acme-p7.test", RoleName.REQUESTER, true);
        acmeInactiveUser = createUser(acmeOrg, engDept, "Inactive User", "inactive@acme-p7.test", RoleName.APPROVER, false);
        betaAdmin = createUser(betaOrg, null, "Beta Admin", "admin@beta-p7.test", RoleName.ADMIN, true);

        acmeAdminToken = login("admin@acme-p7.test");
        acmeManagerToken = login("manager@acme-p7.test");
        acmeApproverToken = login("approver@acme-p7.test");
        acmeRequesterToken = login("requester@acme-p7.test");
        betaAdminToken = login("admin@beta-p7.test");
    }

    @Test
    void submitRequestCreatesInstanceAndRoleTaskAndSyncsStatus() throws Exception {
        UUID wfId = createPublishedWorkflow(acmeAdminToken, "Laptop Request", AssigneeType.ROLE, RoleName.APPROVER, null);

        CreateRequestDto dto = new CreateRequestDto(
            wfId,
            engDept.getId(),
            "MacBook Pro 16",
            "Needed for mobile builds",
            Map.of("amount", 2200, "reason", "Dev hardware"),
            false,
            "req-idem-001"
        );

        MvcResult created = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(dto)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.requestNumber", nnStartsWith("FF-")))
            .andExpect(jsonPath("$.data.status").value("WAITING_FOR_APPROVAL"))
            .andExpect(jsonPath("$.data.workflowInstanceId").exists())
            .andExpect(jsonPath("$.data.tasks", nnHasSize(1)))
            .andExpect(jsonPath("$.data.tasks[0].taskNumber", nnStartsWith("TSK-")))
            .andExpect(jsonPath("$.data.tasks[0].assignedRoleName").value("APPROVER"))
            .andExpect(jsonPath("$.data.tasks[0].priority").value("HIGH"))
            .andReturn();

        UUID requestId = extractId(created);
        UUID taskId = UUID.fromString(
            objectMapper.readTree(created.getResponse().getContentAsString())
                .path("data").path("tasks").get(0).path("id").asText()
        );

        // Duplicate idempotency key rejected with 409
        mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(dto)))
            .andExpect(status().isConflict());

        // Submitted request cannot be edited
        mockMvc.perform(put("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new UpdateRequestDto("Changed", null, null, Map.of()))))
            .andExpect(status().isBadRequest());

        // Approver sees unassigned role task in my-inbox?mode=UNASSIGNED
        mockMvc.perform(get("/api/v1/tasks/my-inbox")
                .header("Authorization", "Bearer " + acmeApproverToken)
                .param("mode", "UNASSIGNED"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", nnHasSize(1)))
            .andExpect(jsonPath("$.data.items[0].id").value(taskId.toString()));

        // Requester does NOT see APPROVER task in their inbox
        mockMvc.perform(get("/api/v1/tasks/my-inbox")
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", nnHasSize(0)));

        // Approver claims task, moves to IN_PROGRESS, and cannot COMPLETE directly in Phase 7
        mockMvc.perform(patch("/api/v1/tasks/" + taskId + "/assign")
                .header("Authorization", "Bearer " + acmeApproverToken)
                .contentType(jsonMediaType())
                .content(toJson(new AssignTaskRequest("CLAIM", null, "Taking this review"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.assignedUserId").value(acmeApprover.getId().toString()));

        mockMvc.perform(patch("/api/v1/tasks/" + taskId + "/status")
                .header("Authorization", "Bearer " + acmeApproverToken)
                .contentType(jsonMediaType())
                .content(toJson(new UpdateTaskStatusRequest(TaskStatus.IN_PROGRESS, "Reviewing specs"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));

        mockMvc.perform(patch("/api/v1/tasks/" + taskId + "/status")
                .header("Authorization", "Bearer " + acmeApproverToken)
                .contentType(jsonMediaType())
                .content(toJson(new UpdateTaskStatusRequest(TaskStatus.COMPLETED, null))))
            .andExpect(status().isBadRequest());

        // Release task back to queue
        mockMvc.perform(patch("/api/v1/tasks/" + taskId + "/assign")
                .header("Authorization", "Bearer " + acmeApproverToken)
                .contentType(jsonMediaType())
                .content(toJson(new AssignTaskRequest("RELEASE", null, "Returning to queue"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.assignedUserId").doesNotExist())
            .andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @Test
    void draftLifecycleSupportsSaveEditValidationAndDelete() throws Exception {
        UUID wfId = createPublishedWorkflow(acmeAdminToken, "Leave Request", AssigneeType.DEPARTMENT_MANAGER, null, null);

        // Save incomplete draft (missing required 'reason') -> allowed while DRAFT
        MvcResult draftRes = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    wfId, engDept.getId(), "Annual Leave", null, Map.of("amount", 3), true, null
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("DRAFT"))
            .andExpect(jsonPath("$.data.workflowInstanceId").doesNotExist())
            .andReturn();

        UUID draftId = extractId(draftRes);

        // Submitting incomplete draft fails form validation (400)
        mockMvc.perform(post("/api/v1/requests/" + draftId + "/submit")
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isBadRequest());

        // Update draft with required fields, then submit
        mockMvc.perform(put("/api/v1/requests/" + draftId)
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new UpdateRequestDto(
                    "Annual Leave Updated", "Family trip", engDept.getId(),
                    Map.of("amount", 3, "reason", "Vacation")
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.title").value("Annual Leave Updated"));

        mockMvc.perform(post("/api/v1/requests/" + draftId + "/submit")
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("WAITING_FOR_APPROVAL"))
            // DEPARTMENT_MANAGER resolved to acmeManager
            .andExpect(jsonPath("$.data.tasks[0].assignedUserId").value(acmeManager.getId().toString()));

        // Create second draft and delete it
        MvcResult draft2 = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(wfId, null, "Throwaway Draft", null, Map.of(), true, null))))
            .andExpect(status().isCreated())
            .andReturn();
        UUID draft2Id = extractId(draft2);

        mockMvc.perform(delete("/api/v1/requests/" + draft2Id)
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/requests/" + draft2Id)
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isNotFound());
    }

    @Test
    void reassignmentValidationCancellationCommentsStatsAndTenantIsolation() throws Exception {
        UUID wfId = createPublishedWorkflow(acmeAdminToken, "Expense Claim", AssigneeType.ROLE, RoleName.APPROVER, null);

        MvcResult res = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    wfId, engDept.getId(), "Conference Travel", null,
                    Map.of("amount", 900, "reason", "KubeCon"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();

        UUID requestId = extractId(res);
        UUID taskId = UUID.fromString(
            objectMapper.readTree(res.getResponse().getContentAsString())
                .path("data").path("tasks").get(0).path("id").asText()
        );

        // Cannot assign to inactive user or cross-org user
        mockMvc.perform(patch("/api/v1/tasks/" + taskId + "/assign")
                .header("Authorization", "Bearer " + acmeManagerToken)
                .contentType(jsonMediaType())
                .content(toJson(new AssignTaskRequest("ASSIGN", acmeInactiveUser.getId(), null))))
            .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/tasks/" + taskId + "/assign")
                .header("Authorization", "Bearer " + acmeManagerToken)
                .contentType(jsonMediaType())
                .content(toJson(new AssignTaskRequest("ASSIGN", betaAdmin.getId(), null))))
            .andExpect(status().isBadRequest());

        // Valid reassign to active org approver
        mockMvc.perform(patch("/api/v1/tasks/" + taskId + "/assign")
                .header("Authorization", "Bearer " + acmeManagerToken)
                .contentType(jsonMediaType())
                .content(toJson(new AssignTaskRequest("ASSIGN", acmeApprover.getId(), "Delegating"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.assignedUserId").value(acmeApprover.getId().toString()));

        // Comments & author-only edit check
        MvcResult commentRes = mockMvc.perform(post("/api/v1/requests/" + requestId + "/comments")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CommentRequestDto("Please prioritize"))))
            .andExpect(status().isCreated())
            .andReturn();
        UUID commentId = extractId(commentRes);

        mockMvc.perform(put("/api/v1/requests/" + requestId + "/comments/" + commentId)
                .header("Authorization", "Bearer " + acmeManagerToken)
                .contentType(jsonMediaType())
                .content(toJson(new CommentRequestDto("Hijack"))))
            .andExpect(status().isForbidden());

        // Cross-tenant isolation -> 404
        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/tasks/" + taskId)
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());

        // Stats endpoints return live counts
        mockMvc.perform(get("/api/v1/requests/stats")
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalRequests").value(1))
            .andExpect(jsonPath("$.data.pendingRequests").value(1));

        mockMvc.perform(get("/api/v1/tasks/stats")
                .header("Authorization", "Bearer " + acmeApproverToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.myAssignedPending").value(1));

        // Cancel request -> cancels instance AND open task
        mockMvc.perform(post("/api/v1/requests/" + requestId + "/cancel")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CancelRequestDto("No longer required"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELLED"))
            .andExpect(jsonPath("$.data.tasks[0].status").value("CANCELLED"));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private UUID createPublishedWorkflow(
        String adminToken,
        String name,
        AssigneeType assigneeType,
        RoleName assigneeRole,
        UUID assigneeUserId
    ) throws Exception {
        WorkflowRequest req = new WorkflowRequest(
            name,
            null,
            "Phase 7 test workflow",
            "Operations",
            new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(
                null,
                "Request Form",
                "Details",
                List.of(
                    new FormFieldDto(null, "amount", "Amount", FormFieldType.NUMBER, null, null, null, true, List.of(), null, 0),
                    new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 1)
                )
            ),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "approval_1", "Manager Review", "Review request", StepType.APPROVAL, 1,
                    assigneeType, assigneeRole, assigneeUserId, null, ApprovalPolicy.ANY_ONE, 24, true, true,
                    Map.of("priority", "HIGH"), 0, 120),
                new WorkflowStepDto(null, "end", "Completed", null, StepType.END, 2, null, null, null, null, null, null, true, true, null, 0, 240)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approval_1", "Submit", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "approval_1", "end", "Done", TransitionRouteType.NEXT, null, 0)
            )
        );

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(req)))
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

    private User createUser(
        Organization org,
        Department dept,
        String fullName,
        String email,
        RoleName roleName,
        boolean active
    ) {
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User user = new User();
        user.setOrganization(org);
        user.setDepartment(dept);
        user.setFullName(fullName);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        user.setActive(active);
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

    private static @NonNull Matcher<String> nnStartsWith(String prefix) {
        return Objects.requireNonNull(startsWith(prefix));
    }
}
