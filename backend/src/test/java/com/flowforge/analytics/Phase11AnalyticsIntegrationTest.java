package com.flowforge.analytics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.approval.dto.ApproveTaskRequest;
import com.flowforge.approval.dto.RejectTaskRequest;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.sla.EscalationTargetType;
import com.flowforge.sla.SlaDurationUnit;
import com.flowforge.sla.dto.EscalationRuleDto;
import com.flowforge.sla.dto.SlaPolicyRequest;
import com.flowforge.sla.entity.SlaTrackingRecord;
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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class Phase11AnalyticsIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private SlaTrackingRecordRepository slaRecordRepository;
    @Autowired private SlaMonitoringService slaMonitoringService;

    private Organization org;
    private Organization emptyOrg;
    private Department financeDept;
    private Department itDept;
    private User admin;
    private User financeManager;
    private User requester;
    private User approver;
    private User emptyOrgAdmin;

    private String adminToken;
    private String managerToken;
    private String requesterToken;
    private String approverToken;
    private String emptyOrgAdminToken;

    @BeforeEach
    void setUp() throws Exception {
        org = createOrg("Phase11 Org");
        emptyOrg = createOrg("Phase11 Empty Org");

        financeDept = createDept(org, "Finance", "FIN");
        itDept = createDept(org, "IT Operations", "IT");

        admin = createUser(org, financeDept, "P11 Admin", "p11admin@flowforge.test", RoleName.ADMIN);
        financeManager = createUser(org, financeDept, "Finance Manager", "p11mgr@flowforge.test", RoleName.MANAGER);
        financeDept.setManager(financeManager);
        departmentRepository.save(financeDept);

        requester = createUser(org, financeDept, "P11 Requester", "p11req@flowforge.test", RoleName.REQUESTER);
        approver = createUser(org, financeDept, "P11 Approver", "p11app@flowforge.test", RoleName.APPROVER);
        emptyOrgAdmin = createUser(emptyOrg, null, "Empty Admin", "p11empty@flowforge.test", RoleName.ADMIN);

        adminToken = login(admin.getEmail());
        managerToken = login(financeManager.getEmail());
        requesterToken = login(requester.getEmail());
        approverToken = login(approver.getEmail());
        emptyOrgAdminToken = login(emptyOrgAdmin.getEmail());
    }

    @Test
    void analyticsReflectsRealRequestsApprovalsSlaEscalationsAndExports() throws Exception {
        UUID wfId = createAndPublishWorkflow("=CMD('calc') Procurement");

        // Configure SLA policy
        SlaPolicyRequest slaReq = new SlaPolicyRequest(
            "P11 SLA", "1h SLA", wfId, null, 1, SlaDurationUnit.HOURS,
            75, Map.of(), true, 1, true,
            List.of(new EscalationRuleDto(null, 1, 0, EscalationTargetType.SPECIFIC_USER, financeManager.getId(), null, false))
        );
        mockMvc.perform(post("/api/v1/sla/policies")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(slaReq)))
            .andExpect(status().isCreated());

        // Submit 2 requests: 1 approved, 1 breached + rejected
        mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(wfId, financeDept.getId(), "Laptop 1", "Desc", Map.of("amount", 1000), false, null))))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(wfId, financeDept.getId(), "Laptop 2", "Desc", Map.of("amount", 2000), false, null))))
            .andExpect(status().isCreated());

        MvcResult inbox = mockMvc.perform(get("/api/v1/tasks/my-inbox")
                .header("Authorization", "Bearer " + approverToken))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode items = objectMapper.readTree(inbox.getResponse().getContentAsString()).path("data").path("items");
        UUID task1 = UUID.fromString(items.get(0).path("id").asText());
        UUID task2 = UUID.fromString(items.get(1).path("id").asText());

        // Approve task1
        mockMvc.perform(post("/api/v1/tasks/" + task1 + "/approve")
                .header("Authorization", "Bearer " + approverToken)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Looks good", false))))
            .andExpect(status().isOk());

        // Force SLA breach + escalation on task2, then reject
        SlaTrackingRecord sla2 = slaRecordRepository.findByTaskId(task2).orElseThrow();
        sla2.setWarningAt(Instant.now().minus(2, ChronoUnit.HOURS));
        sla2.setDueAt(Instant.now().minus(1, ChronoUnit.HOURS));
        slaRecordRepository.saveAndFlush(sla2);
        slaMonitoringService.runMonitoringCycle();

        mockMvc.perform(post("/api/v1/tasks/" + task2 + "/reject")
                .header("Authorization", "Bearer " + approverToken)
                .contentType(jsonMediaType())
                .content(toJson(new RejectTaskRequest("Over budget", "Cap exceeded", false))))
            .andExpect(status().isOk());

        // Verify Executive Overview
        MvcResult ovRes = mockMvc.perform(get("/api/v1/analytics/overview")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.kpis.length()").value(12))
            .andReturn();
        JsonNode kpis = objectMapper.readTree(ovRes.getResponse().getContentAsString()).path("data").path("kpis");
        double totalReqs = findKpi(kpis, "totalRequests");
        assertEquals(2.0, totalReqs);
        assertEquals(1.0, findKpi(kpis, "completedRequests"));
        assertEquals(1.0, findKpi(kpis, "rejectedRequests"));
        assertEquals(1.0, findKpi(kpis, "slaBreachCount"));

        // Verify Request Trends, Status Distribution, Funnel
        mockMvc.perform(get("/api/v1/analytics/requests/trends")
                .param("groupBy", "DAY")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(nnGte(1)));

        mockMvc.perform(get("/api/v1/analytics/requests/status-distribution")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(nnGte(2)));

        mockMvc.perform(get("/api/v1/analytics/requests/funnel")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalSubmitted").value(2))
            .andExpect(jsonPath("$.data.rejectionRate").value(50.0));

        // Verify Approval Analytics, Bottlenecks, Stage Performance
        mockMvc.perform(get("/api/v1/analytics/approvals/overview")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalProcessed").value(2))
            .andExpect(jsonPath("$.data.approvedCount").value(1))
            .andExpect(jsonPath("$.data.rejectedCount").value(1))
            .andExpect(jsonPath("$.data.approvalRate").value(50.0));

        mockMvc.perform(get("/api/v1/analytics/approvals/bottlenecks")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(nnGte(1)));

        mockMvc.perform(get("/api/v1/analytics/approvals/stage-performance")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(nnGte(1)));

        // Verify Workflow, Department, SLA, Escalation, Workload, Insights
        mockMvc.perform(get("/api/v1/analytics/workflows/performance")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].totalExecutions").value(2));

        mockMvc.perform(get("/api/v1/analytics/departments/performance")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].totalRequests").value(2));

        mockMvc.perform(get("/api/v1/analytics/sla/overview")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalRecords").value(2))
            .andExpect(jsonPath("$.data.totalEscalations").value(1));

        mockMvc.perform(get("/api/v1/analytics/sla/escalations")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalEscalations").value(1));

        mockMvc.perform(get("/api/v1/analytics/workload/distribution")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.users.length()").value(nnGte(1)));

        mockMvc.perform(get("/api/v1/analytics/insights")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(nnGte(1)));

        // CSV Export & CSV Injection neutralization
        for (String type : List.of("requests", "workflows", "departments", "sla", "bottlenecks", "workload")) {
            MvcResult csvRes = mockMvc.perform(get("/api/v1/analytics/export/" + type)
                    .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn();
            String body = csvRes.getResponse().getContentAsString();
            assertTrue(body.contains("Generated At (UTC)"));
            if ("workflows".equals(type) || "bottlenecks".equals(type)) {
                assertTrue(body.contains("'=CMD('calc')"));
                assertFalse(body.contains(",\"=CMD"));
            }
        }
    }

    @Test
    void emptyDatasetAndZeroDenominatorSafety() throws Exception {
        mockMvc.perform(get("/api/v1/analytics/overview")
                .header("Authorization", "Bearer " + emptyOrgAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.kpis[0].value").value(0.0));

        mockMvc.perform(get("/api/v1/analytics/requests/funnel")
                .header("Authorization", "Bearer " + emptyOrgAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.overallCompletionRate").value(0.0));

        mockMvc.perform(get("/api/v1/analytics/approvals/overview")
                .header("Authorization", "Bearer " + emptyOrgAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.approvalRate").value(0.0));
    }

    @Test
    void rbacAndTenantIsolationEnforcedOnBackend() throws Exception {
        // Requester cannot access department comparison or team workload
        mockMvc.perform(get("/api/v1/analytics/departments/performance")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/analytics/workload/distribution")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isForbidden());

        // Manager cannot filter by an unauthorized department
        mockMvc.perform(get("/api/v1/analytics/departments/performance")
                .param("departmentId", itDept.getId().toString())
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isForbidden());

        // Manager CAN access their own authorized department
        mockMvc.perform(get("/api/v1/analytics/departments/performance")
                .param("departmentId", financeDept.getId().toString())
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk());
    }

    private double findKpi(JsonNode kpis, String key) {
        for (JsonNode n : kpis) {
            if (key.equals(n.path("key").asText())) {
                return n.path("value").asDouble();
            }
        }
        throw new AssertionError("Missing KPI key: " + key);
    }

    private UUID createAndPublishWorkflow(String name) throws Exception {
        WorkflowRequest wfReq = new WorkflowRequest(
            name, null, "Phase 11 analytics workflow", "Finance",
            new SlaConfigDto(24, 6, true),
            new FormDefinitionDto(null, "Form", null, List.of(
                new FormFieldDto(null, "amount", "Amount", FormFieldType.NUMBER, null, null, null, true, List.of(), null, 0)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "approve", "HOD Approval", null, StepType.APPROVAL, 1,
                    AssigneeType.USER, RoleName.APPROVER, approver.getId(), null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 120),
                new WorkflowStepDto(null, "end", "End", null, StepType.END, 2, null, null, null, null, null, null, true, true, null, 0, 240)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approve", "Submit", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "approve", "end", "Approve", TransitionRouteType.NEXT, null, 1)
            )
        );
        MvcResult res = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(wfReq)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID id = UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("id").asText());
        mockMvc.perform(post("/api/v1/workflows/" + id + "/publish")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
        return id;
    }

    private Organization createOrg(String name) {
        Organization o = new Organization();
        o.setName(name);
        o.setSlug("p11-" + UUID.randomUUID().toString().substring(0, 6));
        o.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.save(o);
    }

    private Department createDept(Organization targetOrg, String name, String code) {
        Department d = new Department();
        d.setOrganization(targetOrg);
        d.setName(name);
        d.setCode(code);
        d.setStatus(DepartmentStatus.ACTIVE);
        return departmentRepository.save(d);
    }

    private User createUser(Organization targetOrg, Department targetDept, String name, String email, RoleName roleName) {
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User u = new User();
        u.setOrganization(targetOrg);
        u.setDepartment(targetDept);
        u.setFullName(name);
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        u.setActive(true);
        u.setRoles(Set.of(role));
        return userRepository.save(u);
    }

    private String login(String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(jsonMediaType())
                .content(toJson(Map.of("email", email, "password", TEST_PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("accessToken").asText();
    }

    @NonNull
    private static Matcher<Integer> nnGte(int min) {
        return Objects.requireNonNull(greaterThanOrEqualTo(min));
    }

    @NonNull
    private MediaType jsonMediaType() {
        return Objects.requireNonNull(MediaType.APPLICATION_JSON);
    }

    @NonNull
    private String toJson(Object value) throws Exception {
        return Objects.requireNonNull(objectMapper.writeValueAsString(value));
    }
}
