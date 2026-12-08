package com.flowforge.sla;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.approval.dto.ApproveTaskRequest;
import com.flowforge.approval.dto.DelegateTaskRequest;
import com.flowforge.approval.dto.RequestInfoRequest;
import com.flowforge.approval.dto.ResubmitRequestDto;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.sla.dto.EscalationRuleDto;
import com.flowforge.sla.dto.SlaPolicyRequest;
import com.flowforge.sla.dto.UpdateSlaPolicyStatusRequest;
import com.flowforge.sla.entity.EscalationRecord;
import com.flowforge.sla.entity.SlaTrackingRecord;
import com.flowforge.sla.repository.EscalationRecordRepository;
import com.flowforge.sla.repository.SlaEventRepository;
import com.flowforge.sla.repository.SlaTrackingRecordRepository;
import com.flowforge.sla.service.SlaMonitoringService;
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

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SlaAndEscalationIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private SlaTrackingRecordRepository slaRecordRepository;
    @Autowired private SlaEventRepository slaEventRepository;
    @Autowired private EscalationRecordRepository escalationRepository;
    @Autowired private SlaMonitoringService monitoringService;

    private Organization acmeOrg;
    private Organization betaOrg;
    private Department engDept;

    private User acmeAdmin;
    private User acmeManager;
    private User acmeApprover1;
    private User acmeApprover2;
    private User acmeRequester;
    private User acmeRequester2;

    private String adminToken;
    private String managerToken;
    private String approver1Token;
    private String approver2Token;
    private String requesterToken;
    private String requester2Token;
    private String betaAdminToken;

    @BeforeEach
    void setUp() throws Exception {
        acmeOrg = createOrganization("Acme Phase9", "acme-phase9");
        betaOrg = createOrganization("Beta Phase9", "beta-phase9");

        engDept = new Department();
        engDept.setOrganization(acmeOrg);
        engDept.setName("Engineering");
        engDept.setCode("ENG");
        engDept.setStatus(DepartmentStatus.ACTIVE);
        engDept = departmentRepository.save(Objects.requireNonNull(engDept));

        acmeAdmin = createUser(acmeOrg, engDept, "Acme Admin", "admin@acme-p9.test", RoleName.ADMIN);
        acmeManager = createUser(acmeOrg, engDept, "Dept Head", "manager@acme-p9.test", RoleName.MANAGER);
        engDept.setManager(acmeManager);
        departmentRepository.save(Objects.requireNonNull(engDept));

        acmeApprover1 = createUser(acmeOrg, engDept, "Approver One", "approver1@acme-p9.test", RoleName.APPROVER);
        acmeApprover2 = createUser(acmeOrg, engDept, "Approver Two", "approver2@acme-p9.test", RoleName.APPROVER);
        acmeRequester = createUser(acmeOrg, engDept, "Requester", "requester@acme-p9.test", RoleName.REQUESTER);
        acmeRequester2 = createUser(acmeOrg, engDept, "Other Requester", "other-requester@acme-p9.test", RoleName.REQUESTER);
        createUser(betaOrg, null, "Beta Admin", "admin@beta-p9.test", RoleName.ADMIN);

        adminToken = login("admin@acme-p9.test");
        managerToken = login("manager@acme-p9.test");
        approver1Token = login("approver1@acme-p9.test");
        approver2Token = login("approver2@acme-p9.test");
        requesterToken = login("requester@acme-p9.test");
        requester2Token = login("other-requester@acme-p9.test");
        betaAdminToken = login("admin@beta-p9.test");
    }

    @Test
    void policyCrudPermissionsAndTenantIsolation() throws Exception {
        UUID wfId = createPublishedWorkflow(adminToken, "Policy Scope WF");

        SlaPolicyRequest policyReq = new SlaPolicyRequest(
            "24h Standard SLA",
            "Default SLA with 2 escalation levels",
            wfId,
            null,
            24,
            SlaDurationUnit.HOURS,
            75,
            Map.of("HIGH", 8),
            true,
            2,
            true,
            List.of(
                new EscalationRuleDto(null, 1, 60, EscalationTargetType.DEPARTMENT_HEAD, null, null, false),
                new EscalationRuleDto(null, 2, 180, EscalationTargetType.WORKFLOW_ADMIN, null, null, true)
            )
        );

        // Requester cannot create SLA policy -> 403
        mockMvc.perform(post("/api/v1/sla/policies")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(policyReq)))
            .andExpect(status().isForbidden());

        // Admin creates SLA policy -> 201
        MvcResult created = mockMvc.perform(post("/api/v1/sla/policies")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(policyReq)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.name").value("24h Standard SLA"))
            .andExpect(jsonPath("$.data.escalationRules", nnHasSize(2)))
            .andReturn();
        UUID policyId = extractId(created);

        // Toggle status
        mockMvc.perform(patch("/api/v1/sla/policies/" + policyId + "/status")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(new UpdateSlaPolicyStatusRequest(false))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.active").value(false));

        // Cross-org access -> 404
        mockMvc.perform(get("/api/v1/sla/policies/" + policyId)
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());

        // Delete
        mockMvc.perform(delete("/api/v1/sla/policies/" + policyId)
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
    }

    @Test
    void slaLifecycleWarningOverdueEscalationAndDuplicatePrevention() throws Exception {
        UUID wfId = createPublishedWorkflow(adminToken, "Escalation Flow");

        SlaPolicyRequest policyReq = new SlaPolicyRequest(
            "Priority SLA",
            null,
            wfId,
            null,
            24,
            SlaDurationUnit.HOURS,
            75,
            Map.of("HIGH", 4),
            true,
            2,
            true,
            List.of(
                new EscalationRuleDto(null, 1, 60, EscalationTargetType.DEPARTMENT_HEAD, null, null, false),
                new EscalationRuleDto(null, 2, 180, EscalationTargetType.WORKFLOW_ADMIN, null, null, true)
            )
        );

        mockMvc.perform(post("/api/v1/sla/policies")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(policyReq)))
            .andExpect(status().isCreated());

        // Submit request -> step has HIGH priority -> SLA uses 4h override
        MvcResult reqRes = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    wfId, engDept.getId(), "Urgent Laptop", null,
                    Map.of("amount", 1500, "reason", "Broken screen"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        UUID taskId = extractFirstTaskId(reqRes);

        // Verify SLA record started
        mockMvc.perform(get("/api/v1/sla/tasks/" + taskId)
                .header("Authorization", "Bearer " + approver1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("ACTIVE"))
            .andExpect(jsonPath("$.data.currentEscalationLevel").value(0));

        SlaTrackingRecord record = slaRecordRepository.findByTaskId(taskId).orElseThrow();
        Instant originalDueAt = record.getDueAt();
        Instant originalStartedAt = record.getStartedAt();

        // Delegating task must NOT reset startedAt or dueAt
        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/delegate")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new DelegateTaskRequest(acmeApprover2.getId(), "Out today"))))
            .andExpect(status().isOk());

        SlaTrackingRecord afterDelegate = slaRecordRepository.findByTaskId(taskId).orElseThrow();
        assertEquals(originalStartedAt, afterDelegate.getStartedAt());
        assertEquals(originalDueAt, afterDelegate.getDueAt());
        assertEquals(acmeApprover2.getId(), afterDelegate.getAssignedUser().getId());

        // Simulate approaching warning threshold (warningAt in the past, dueAt in future)
        afterDelegate.setWarningAt(Instant.now().minus(5, ChronoUnit.MINUTES));
        slaRecordRepository.saveAndFlush(afterDelegate);

        monitoringService.runMonitoringCycle();
        SlaTrackingRecord afterWarning = slaRecordRepository.findByTaskId(taskId).orElseThrow();
        assertEquals(SlaStatus.WARNING, afterWarning.getStatus());

        // Running cycle again should NOT duplicate WARNING event
        monitoringService.runMonitoringCycle();
        long warningEvents = slaEventRepository.findByTaskIdAndOrganizationIdOrderByOccurredAtAsc(taskId, acmeOrg.getId())
            .stream().filter(e -> e.getEventType() == SlaEventType.WARNING).count();
        assertEquals(1L, warningEvents);

        // Simulate overdue by 2 hours (triggers BREACHED + Level 1 escalation to Dept Head)
        afterWarning.setDueAt(Instant.now().minus(120, ChronoUnit.MINUTES));
        slaRecordRepository.saveAndFlush(afterWarning);

        monitoringService.runMonitoringCycle();
        SlaTrackingRecord afterEsc1 = slaRecordRepository.findByTaskId(taskId).orElseThrow();
        assertEquals(SlaStatus.OVERDUE, afterEsc1.getStatus());
        assertTrue(afterEsc1.isOverdue());
        assertEquals(1, afterEsc1.getCurrentEscalationLevel());

        // Simulate overdue by 4 hours -> triggers Level 2 escalation to Workflow Admin with reassignTask=true
        afterEsc1.setDueAt(Instant.now().minus(240, ChronoUnit.MINUTES));
        slaRecordRepository.saveAndFlush(afterEsc1);

        monitoringService.runMonitoringCycle();
        // Second cycle must NOT duplicate Level 2 escalation
        monitoringService.runMonitoringCycle();

        SlaTrackingRecord afterEsc2 = slaRecordRepository.findByTaskId(taskId).orElseThrow();
        assertEquals(2, afterEsc2.getCurrentEscalationLevel());
        assertEquals(acmeAdmin.getId(), afterEsc2.getAssignedUser().getId());
        assertEquals(2L, escalationRepository.countByOrganizationId(acmeOrg.getId()));

        // Overdue & Escalations REST endpoints return real data
        mockMvc.perform(get("/api/v1/sla/overdue")
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", nnHasSize(1)));

        mockMvc.perform(get("/api/v1/escalations")
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", nnHasSize(2)));

        // Admin approves escalated task -> SLA stops and marks COMPLETED (withinSla = false)
        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/approve")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Escalated approval", false))))
            .andExpect(status().isOk());

        SlaTrackingRecord completed = slaRecordRepository.findByTaskId(taskId).orElseThrow();
        assertEquals(SlaStatus.COMPLETED, completed.getStatus());
        assertFalse(Boolean.TRUE.equals(completed.getWithinSla()));
        assertNotNull(completed.getActualDurationSeconds());

        // Dashboard analytics reflect real DB counts
        mockMvc.perform(get("/api/v1/sla/dashboard")
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.breachedSla").value(1))
            .andExpect(jsonPath("$.data.totalEscalations").value(2))
            .andExpect(jsonPath("$.data.byDepartment", nnHasSize(1)))
            .andExpect(jsonPath("$.data.byWorkflow", nnHasSize(1)));
    }

    @Test
    void pauseAndResumeExtendsDeadlineAndCompletesWithinSla() throws Exception {
        UUID wfId = createPublishedWorkflow(adminToken, "Pause Resume Flow");

        MvcResult reqRes = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    wfId, engDept.getId(), "Training Budget", null,
                    Map.of("amount", 600, "reason", "Workshop"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        UUID requestId = extractId(reqRes);
        UUID taskId = extractFirstTaskId(reqRes);

        // Request info -> SLA PAUSED
        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/request-information")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new RequestInfoRequest("Provide syllabus link", null))))
            .andExpect(status().isOk());

        SlaTrackingRecord paused = slaRecordRepository.findByTaskId(taskId).orElseThrow();
        assertEquals(SlaStatus.PAUSED, paused.getStatus());
        assertNotNull(paused.getPausedAt());
        Instant dueBeforePause = paused.getDueAt();

        // Backdate pausedAt by 60 seconds so resume produces a measurable offset
        paused.setPausedAt(Instant.now().minusSeconds(60));
        slaRecordRepository.saveAndFlush(paused);

        mockMvc.perform(post("/api/v1/requests/" + requestId + "/resubmit")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new ResubmitRequestDto(Map.of("reason", "Workshop + URL"), "Added URL"))))
            .andExpect(status().isOk());

        SlaTrackingRecord resumed = slaRecordRepository.findByTaskId(taskId).orElseThrow();
        assertEquals(SlaStatus.ACTIVE, resumed.getStatus());
        assertTrue(resumed.getTotalPausedSeconds() >= 59);
        assertTrue(resumed.getDueAt().isAfter(dueBeforePause));

        // Approve within SLA -> withinSla = true
        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Approved on time", false))))
            .andExpect(status().isOk());

        SlaTrackingRecord completed = slaRecordRepository.findByTaskId(taskId).orElseThrow();
        assertEquals(SlaStatus.COMPLETED, completed.getStatus());
        assertTrue(Boolean.TRUE.equals(completed.getWithinSla()));
    }

    @Test
    void taskEscalationHistoryEnforcesTaskVisibility() throws Exception {
        UUID wfId = createPublishedWorkflow(adminToken, "Escalation Visibility Flow");

        MvcResult reqRes = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    wfId, engDept.getId(), "Visibility Request", null,
                    Map.of("amount", 100, "reason", "Access check"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        UUID taskId = extractFirstTaskId(reqRes);

        SlaTrackingRecord record = slaRecordRepository.findByTaskId(taskId).orElseThrow();
        EscalationRecord escalation = new EscalationRecord();
        escalation.setOrganizationId(acmeOrg.getId());
        escalation.setSlaRecord(record);
        escalation.setTask(record.getTask());
        escalation.setRequest(record.getRequest());
        escalation.setEscalationLevel(1);
        escalation.setTargetType(EscalationTargetType.DEPARTMENT_HEAD);
        escalation.setTargetUser(acmeManager);
        escalation.setNotes("Sensitive escalation notes");
        escalation.setEscalatedAt(Instant.now());
        escalationRepository.saveAndFlush(escalation);

        String path = "/api/v1/sla/tasks/" + taskId + "/escalations";

        mockMvc.perform(get(path)
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", nnHasSize(1)))
            .andExpect(jsonPath("$.data[0].taskId").value(taskId.toString()))
            .andExpect(jsonPath("$.data[0].notes").value("Sensitive escalation notes"))
            .andExpect(jsonPath("$.data[0].targetUserName").value(acmeManager.getFullName()));

        mockMvc.perform(get(path)
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", nnHasSize(1)));

        mockMvc.perform(get(path)
                .header("Authorization", "Bearer " + approver1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", nnHasSize(1)));

        MvcResult forbiddenApprover = mockMvc.perform(get(path)
                .header("Authorization", "Bearer " + approver2Token))
            .andExpect(status().isForbidden())
            .andReturn();
        assertFalse(forbiddenApprover.getResponse().getContentAsString().contains("Sensitive escalation notes"));
        assertFalse(forbiddenApprover.getResponse().getContentAsString().contains(acmeManager.getFullName()));

        mockMvc.perform(get(path)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", nnHasSize(1)));

        MvcResult forbiddenRequester = mockMvc.perform(get(path)
                .header("Authorization", "Bearer " + requester2Token))
            .andExpect(status().isForbidden())
            .andReturn();
        assertFalse(forbiddenRequester.getResponse().getContentAsString().contains("Sensitive escalation notes"));
        assertFalse(forbiddenRequester.getResponse().getContentAsString().contains(acmeManager.getFullName()));

        mockMvc.perform(get(path)
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/sla/tasks/" + UUID.randomUUID() + "/escalations")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isNotFound());

        MvcResult noEscalationRes = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    wfId, engDept.getId(), "No Escalation Request", null,
                    Map.of("amount", 200, "reason", "No escalation"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        UUID noEscalationTaskId = extractFirstTaskId(noEscalationRes);

        mockMvc.perform(get("/api/v1/sla/tasks/" + noEscalationTaskId + "/escalations")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", nnHasSize(0)));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private UUID createPublishedWorkflow(String token, String name) throws Exception {
        WorkflowRequest req = new WorkflowRequest(
            name, null, "Phase 9 SLA test workflow", "Operations",
            new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(null, "Form", null, List.of(
                new FormFieldDto(null, "amount", "Amount", FormFieldType.NUMBER, null, null, null, true, List.of(), null, 0),
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 1)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "approval_1", "Approval", null, StepType.APPROVAL, 1,
                    AssigneeType.USER, RoleName.APPROVER, acmeApprover1.getId(), null, ApprovalPolicy.ANY_ONE, 24, true, true,
                    Map.of("priority", "HIGH"), 0, 120),
                new WorkflowStepDto(null, "end", "End", null, StepType.END, 2, null, null, null, null, null, null, true, true, null, 0, 240)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approval_1", "Go", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "approval_1", "end", "Done", TransitionRouteType.NEXT, null, 0)
            )
        );

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + token)
                .contentType(jsonMediaType())
                .content(toJson(req)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID wfId = extractId(created);

        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + token))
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

    private User createUser(Organization org, Department dept, String fullName, String email, RoleName roleName) {
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User user = new User();
        user.setOrganization(org);
        user.setDepartment(dept);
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

    private UUID extractId(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(root.path("data").path("id").asText());
    }

    private UUID extractFirstTaskId(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(root.path("data").path("tasks").get(0).path("id").asText());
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
}
