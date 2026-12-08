package com.flowforge.approval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.approval.dto.ApproveTaskRequest;
import com.flowforge.approval.dto.RejectTaskRequest;
import com.flowforge.approval.entity.ApprovalRecord;
import com.flowforge.approval.repository.ApprovalRecordRepository;
import com.flowforge.approval.service.ApprovalService;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.security.CustomUserDetails;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.AfterAll;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ApprovalConcurrencyAndHistoryAuthIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ApprovalService approvalService;
    @Autowired private ApprovalRecordRepository approvalRecordRepository;

    private Organization acmeOrg;
    private Organization betaOrg;
    private Department engDept;
    private User admin;
    private User approver1;
    private User approver2;
    private User requester;

    private String adminToken;
    private String managerToken;
    private String approver1Token;
    private String approver2Token;
    private String requesterToken;
    private String otherRequesterToken;
    private String betaAdminToken;

    @org.junit.jupiter.api.BeforeAll
    void setUp() throws Exception {
        String suf = UUID.randomUUID().toString().substring(0, 8);
        acmeOrg = createOrganization("Acme Cc " + suf, "acme-cc-" + suf);
        betaOrg = createOrganization("Beta Cc " + suf, "beta-cc-" + suf);

        engDept = new Department();
        engDept.setOrganization(acmeOrg);
        engDept.setName("Engineering");
        engDept.setCode("ENG-" + suf.substring(0, 4));
        engDept.setStatus(DepartmentStatus.ACTIVE);
        engDept = departmentRepository.save(engDept);

        Department betaDept = new Department();
        betaDept.setOrganization(betaOrg);
        betaDept.setName("Beta Eng");
        betaDept.setCode("BENG" + suf.substring(0, 3));
        betaDept.setStatus(DepartmentStatus.ACTIVE);
        departmentRepository.save(betaDept);

        admin = createUser(acmeOrg, engDept, "Admin", "admin+" + suf + "@acme-cc.test", RoleName.ADMIN, true);
        createUser(acmeOrg, engDept, "Manager", "manager+" + suf + "@acme-cc.test", RoleName.MANAGER, true);
        approver1 = createUser(acmeOrg, engDept, "Approver One", "approver1+" + suf + "@acme-cc.test", RoleName.APPROVER, true);
        approver2 = createUser(acmeOrg, engDept, "Approver Two", "approver2+" + suf + "@acme-cc.test", RoleName.APPROVER, true);
        requester = createUser(acmeOrg, engDept, "Requester", "requester+" + suf + "@acme-cc.test", RoleName.REQUESTER, true);
        createUser(acmeOrg, engDept, "Other Req", "otherreq+" + suf + "@acme-cc.test", RoleName.REQUESTER, true);
        String betaAdminEmail = "betaadmin+" + suf + "@beta-cc.test";
        createUser(betaOrg, betaDept, "Beta Admin", betaAdminEmail, RoleName.ADMIN, true);

        adminToken = login("admin+" + suf + "@acme-cc.test");
        managerToken = login("manager+" + suf + "@acme-cc.test");
        approver1Token = login("approver1+" + suf + "@acme-cc.test");
        approver2Token = login("approver2+" + suf + "@acme-cc.test");
        requesterToken = login("requester+" + suf + "@acme-cc.test");
        otherRequesterToken = login("otherreq+" + suf + "@acme-cc.test");
        betaAdminToken = login("betaadmin+" + suf + "@beta-cc.test");
    }

    @Test
    void f05_concurrentApprovals_onlyOneTerminalDecisionRecorded() throws Exception {
        UUID wfId = createSingleStepWorkflow(adminToken, "F05 Concurrent " + UUID.randomUUID());
        MvcResult created = submitRequest(requesterToken, wfId, "Concurrent approve");
        UUID requestId = extractId(created);
        UUID taskId = extractFirstTaskId(created);

        CustomUserDetails p1 = principalFor(approver1);
        CustomUserDetails p2 = principalFor(admin); // admin is also allowed to act? admin is privileged but action requires assignment/eligibility; use approver1 twice via same eligible user
        // use two different eligible actors? easier: same approver called twice concurrently is enough to prove race; also test distinct.
        CustomUserDetails approverPrincipal = principalFor(approver1);

        runConcurrently(
            () -> approvalService.approveTask(approverPrincipal, taskId, new ApproveTaskRequest("ok-1", false)),
            () -> approvalService.approveTask(approverPrincipal, taskId, new ApproveTaskRequest("ok-2", false))
        );

        JsonNode history = getJson(adminToken, "/api/v1/requests/" + requestId + "/approval-history");
        long terminal = countTerminalDecisions(history);
        assertThat(terminal).isEqualTo(1);

        JsonNode detail = getJson(adminToken, "/api/v1/requests/" + requestId);
        assertThat(detail.path("data").path("status").asText()).isIn("COMPLETED", "APPROVED");
    }

    @Test
    void f05_concurrentApproveAndReject_onlyOneTerminalDecision() throws Exception {
        UUID wfId = createSingleStepWorkflow(adminToken, "F05 Conflict " + UUID.randomUUID());
        MvcResult created = submitRequest(requesterToken, wfId, "Conflict");
        UUID requestId = extractId(created);
        UUID taskId = extractFirstTaskId(created);

        CustomUserDetails approverPrincipal = principalFor(approver1);
        runConcurrently(
            () -> approvalService.approveTask(approverPrincipal, taskId, new ApproveTaskRequest("approve", false)),
            () -> approvalService.rejectTask(approverPrincipal, taskId, new RejectTaskRequest("reject", "conflict", false))
        );

        JsonNode history = getJson(adminToken, "/api/v1/requests/" + requestId + "/approval-history");
        long terminal = countTerminalDecisions(history);
        assertThat(terminal).isEqualTo(1);

        JsonNode detail = getJson(adminToken, "/api/v1/requests/" + requestId);
        assertThat(detail.path("data").path("status").asText()).isIn("COMPLETED", "REJECTED", "APPROVED");
    }

    @Test
    void f12_3_approvedDecisionIsPersistedWithTerminalFlag() throws Exception {
        UUID wfId = createSingleStepWorkflow(adminToken, "F12.3 Terminal " + UUID.randomUUID());
        MvcResult created = submitRequest(requesterToken, wfId, "Terminal flag");
        UUID taskId = extractFirstTaskId(created);

        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new ApproveTaskRequest("terminal", false))))
            .andExpect(status().isOk());

        List<ApprovalRecord> records = approvalRecordRepository
            .findByTaskIdAndOrgOrderByDecidedAtAsc(taskId, acmeOrg.getId());
        assertThat(records).hasSize(1);
        assertThat(records.get(0).getDecision()).isEqualTo(ApprovalDecision.APPROVED);
        assertThat(records.get(0).getTerminalFlag()).isTrue();
    }

    @Test
    void f12_3_concurrentAllApproversDecisionsAreBothCounted() throws Exception {
        UUID wfId = createPolicyWorkflow(adminToken, "F12.3 Concurrent ALL " + UUID.randomUUID(),
            ApprovalPolicy.ALL_APPROVERS);
        MvcResult created = submitRequest(requesterToken, wfId, "Concurrent all");
        UUID requestId = extractId(created);
        UUID approver1TaskId = taskIdFor(created, approver1);
        UUID approver2TaskId = taskIdFor(created, approver2);
        assertThat(approver1TaskId).isNotEqualTo(approver2TaskId);

        runConcurrentlyExpectSuccess(
            () -> approvalService.approveTask(principalFor(approver1), approver1TaskId,
                new ApproveTaskRequest("ok-1", false)),
            () -> approvalService.approveTask(principalFor(approver2), approver2TaskId,
                new ApproveTaskRequest("ok-2", false))
        );

        JsonNode history = getJson(adminToken, "/api/v1/requests/" + requestId + "/approval-history");
        assertThat(countTerminalDecisions(history)).isEqualTo(2);

        JsonNode detail = getJson(adminToken, "/api/v1/requests/" + requestId);
        assertThat(detail.path("data").path("status").asText()).isIn("COMPLETED", "APPROVED");
    }

    @Test
    void f05_legitimatePoliciesStillWork_anyOne_allApprovers_sequential() throws Exception {
        // ANY_ONE (single-step workflow already proves this)
        UUID anyOneWf = createSingleStepWorkflow(adminToken, "ANYONE " + UUID.randomUUID());
        MvcResult anyOneReq = submitRequest(requesterToken, anyOneWf, "anyone");
        UUID anyOneTask = extractFirstTaskId(anyOneReq);
        mockMvc.perform(post("/api/v1/tasks/" + anyOneTask + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new ApproveTaskRequest("ok", false))))
            .andExpect(status().isOk());

        // ALL_APPROVERS
        UUID allWf = createPolicyWorkflow(adminToken, "ALL " + UUID.randomUUID(), ApprovalPolicy.ALL_APPROVERS);
        MvcResult allReq = submitRequest(requesterToken, allWf, "all");
        UUID allRequestId = extractId(allReq);
        UUID allTask1 = extractFirstTaskId(allReq);
        mockMvc.perform(post("/api/v1/tasks/" + allTask1 + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new ApproveTaskRequest("first", false))))
            .andExpect(status().isOk());
        // second approver approves the other open task for same request
        JsonNode allDetail = getJson(adminToken, "/api/v1/requests/" + allRequestId);
        UUID allTask2 = findPendingTaskId(allDetail, allTask1);
        mockMvc.perform(post("/api/v1/tasks/" + allTask2 + "/approve")
                .header("Authorization", "Bearer " + approver2Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new ApproveTaskRequest("second", false))))
            .andExpect(status().isOk());
        JsonNode allAfter = getJson(adminToken, "/api/v1/requests/" + allRequestId);
        assertThat(allAfter.path("data").path("status").asText()).isIn("COMPLETED", "APPROVED");

        // SEQUENTIAL
        UUID seqWf = createPolicyWorkflow(adminToken, "SEQ " + UUID.randomUUID(), ApprovalPolicy.SEQUENTIAL);
        MvcResult seqReq = submitRequest(requesterToken, seqWf, "seq");
        UUID seqRequestId = extractId(seqReq);
        UUID seqTask1 = extractFirstTaskId(seqReq);
        mockMvc.perform(post("/api/v1/tasks/" + seqTask1 + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new ApproveTaskRequest("s1", false))))
            .andExpect(status().isOk());
        JsonNode seqMid = getJson(adminToken, "/api/v1/requests/" + seqRequestId);
        UUID seqTask2 = findPendingTaskId(seqMid, seqTask1);
        mockMvc.perform(post("/api/v1/tasks/" + seqTask2 + "/approve")
                .header("Authorization", "Bearer " + approver2Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new ApproveTaskRequest("s2", false))))
            .andExpect(status().isOk());
        JsonNode seqAfter = getJson(adminToken, "/api/v1/requests/" + seqRequestId);
        assertThat(seqAfter.path("data").path("status").asText()).isIn("COMPLETED", "APPROVED");
    }

    @Test
    void approvalHistory_enforcesAssignmentAndOrgIsolation() throws Exception {
        UUID wfId = createSingleStepWorkflow(adminToken, "HIST " + UUID.randomUUID());
        MvcResult created = submitRequest(requesterToken, wfId, "Hist");
        UUID requestId = extractId(created);
        UUID taskId = extractFirstTaskId(created);

        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/approve")
                .header("Authorization", "Bearer " + approver1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new ApproveTaskRequest("ok", false))))
            .andExpect(status().isOk());

        // owner can access
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/approval-history")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(1)));
        // assigned approver can access
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/approval-history")
                .header("Authorization", "Bearer " + approver1Token))
            .andExpect(status().isOk());
        // admin/manager can access
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/approval-history")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/approval-history")
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk());
        // unassigned approver denied
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/approval-history")
                .header("Authorization", "Bearer " + approver2Token))
            .andExpect(status().isForbidden());
        // unrelated requester denied
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/approval-history")
                .header("Authorization", "Bearer " + otherRequesterToken))
            .andExpect(status().isForbidden());
        // cross-org denied (404)
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/approval-history")
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());
    }

    // ---- helpers ----

    private void runConcurrently(Runnable a, Runnable b) throws Exception {
        // at least one should fail with conflict; not both succeed
        assertThat(runConcurrentlyAndCountFailures(a, b)).isGreaterThanOrEqualTo(1);
    }

    private void runConcurrentlyExpectSuccess(Runnable a, Runnable b) throws Exception {
        assertThat(runConcurrentlyAndCountFailures(a, b)).isZero();
    }

    private int runConcurrentlyAndCountFailures(Runnable a, Runnable b) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger failures = new AtomicInteger();
        Future<?> f1 = pool.submit(() -> { ready.countDown(); await(start); try { a.run(); } catch (Exception e) { failures.incrementAndGet(); } });
        Future<?> f2 = pool.submit(() -> { ready.countDown(); await(start); try { b.run(); } catch (Exception e) { failures.incrementAndGet(); } });
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        pool.shutdownNow();
        return failures.get();
    }

    private void await(CountDownLatch latch) {
        try { latch.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private long countTerminalDecisions(JsonNode history) {
        long n = 0;
        for (JsonNode r : history.path("data")) {
            String d = r.path("decision").asText();
            if ("APPROVED".equals(d) || "REJECTED".equals(d) || "SENT_BACK".equals(d)) n++;
        }
        return n;
    }

    private CustomUserDetails principalFor(User user) {
        User loaded = userRepository.findByIdWithDetails(user.getId()).orElseThrow();
        return new CustomUserDetails(loaded);
    }

    private UUID findPendingTaskId(JsonNode requestDetail, UUID excludeTaskId) {
        for (JsonNode t : requestDetail.path("data").path("tasks")) {
            String st = t.path("status").asText();
            UUID id = UUID.fromString(t.path("id").asText());
            if (!id.equals(excludeTaskId) && ("PENDING".equals(st) || "IN_PROGRESS".equals(st))) return id;
        }
        // fallback: return any other task
        for (JsonNode t : requestDetail.path("data").path("tasks")) {
            UUID id = UUID.fromString(t.path("id").asText());
            if (!id.equals(excludeTaskId)) return id;
        }
        throw new IllegalStateException("No second task found");
    }

    private JsonNode getJson(String token, String url) throws Exception {
        MvcResult r = mockMvc.perform(get(url).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(r.getResponse().getContentAsString());
    }

    private UUID createSingleStepWorkflow(String token, String name) throws Exception {
        return createPolicyWorkflow(token, name, ApprovalPolicy.ANY_ONE);
    }

    private UUID createPolicyWorkflow(String token, String name, ApprovalPolicy policy) throws Exception {
        Map<String, Object> config = policy == ApprovalPolicy.ANY_ONE
            ? Map.of("allowSelfApproval", false)
            : Map.of("approverUserIds", List.of(approver1.getId().toString(), approver2.getId().toString()));

        WorkflowRequest req = new WorkflowRequest(
            name, null, "authz test workflow", "Finance",
            new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(null, "Form", null, List.of(
                new FormFieldDto(null, "amount", "Amount", FormFieldType.NUMBER, null, null, null, true, List.of(), null, 0),
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 1)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "approval_1", "Approval", null, StepType.APPROVAL, 1,
                    AssigneeType.USER, RoleName.APPROVER, approver1.getId(), null, policy, 24, true, true, config, 0, 120),
                new WorkflowStepDto(null, "end", "End", null, StepType.END, 2, null, null, null, null, null, null, true, true, null, 0, 240)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approval_1", "Go", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "approval_1", "end", "Done", TransitionRouteType.NEXT, null, 0)
            )
        );

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(req)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID wfId = extractId(created);
        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());
        return wfId;
    }

    private MvcResult submitRequest(String token, UUID wfId, String title) throws Exception {
        return mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new CreateRequestDto(
                    wfId, engDept.getId(), title, null,
                    Map.of("amount", 1000, "reason", "Need it"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
    }

    private Organization createOrganization(String name, String slug) {
        Organization org = new Organization();
        org.setName(name);
        org.setSlug(slug);
        org.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.save(org);
    }

    private User createUser(Organization org, Department dept, String fullName, String email, RoleName roleName, boolean active) {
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
                .contentType(MediaType.APPLICATION_JSON)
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

    private UUID taskIdFor(MvcResult result, User assignee) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        for (JsonNode task : root.path("data").path("tasks")) {
            if (assignee.getId().toString().equals(task.path("assignedUserId").asText())) {
                return UUID.fromString(task.path("id").asText());
            }
        }
        throw new IllegalStateException("No task assigned to user " + assignee.getEmail());
    }

    private String toJson(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
