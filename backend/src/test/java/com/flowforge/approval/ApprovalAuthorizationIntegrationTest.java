package com.flowforge.approval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.approval.dto.ApproveTaskRequest;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.ApprovalPolicy;
import com.flowforge.workflow.AssigneeType;
import com.flowforge.workflow.FormFieldType;
import com.flowforge.workflow.dto.SlaConfigDto;
import com.flowforge.workflow.StepType;
import com.flowforge.workflow.TransitionRouteType;
import com.flowforge.workflow.dto.FormDefinitionDto;
import com.flowforge.workflow.dto.FormFieldDto;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowStepDto;
import com.flowforge.workflow.dto.WorkflowTransitionDto;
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

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ApprovalAuthorizationIntegrationTest {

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

    private User assignedApprover;
    private User otherApprover;

    private String adminToken;
    private String managerToken;
    private String assignedApproverToken;
    private String otherApproverToken;
    private String requesterToken;
    private String otherRequesterToken;
    private String betaAdminToken;

    @BeforeEach
    void setUp() throws Exception {
        acmeOrg = createOrganization("Acme AuthZ", "acme-authz");
        betaOrg = createOrganization("Beta AuthZ", "beta-authz");

        engDept = new Department();
        engDept.setOrganization(acmeOrg);
        engDept.setName("Engineering");
        engDept.setCode("ENG");
        engDept.setStatus(DepartmentStatus.ACTIVE);
        engDept = departmentRepository.save(engDept);

        Department betaDept = new Department();
        betaDept.setOrganization(betaOrg);
        betaDept.setName("Beta Eng");
        betaDept.setCode("BENG");
        betaDept.setStatus(DepartmentStatus.ACTIVE);
        departmentRepository.save(betaDept);

        createUser(acmeOrg, engDept, "Acme Admin", "admin@acme-authz.test", RoleName.ADMIN, true);
        createUser(acmeOrg, engDept, "Acme Manager", "manager@acme-authz.test", RoleName.MANAGER, true);
        assignedApprover = createUser(acmeOrg, engDept, "Assigned Approver", "assigned@acme-authz.test", RoleName.APPROVER, true);
        otherApprover = createUser(acmeOrg, engDept, "Other Approver", "other@acme-authz.test", RoleName.APPROVER, true);
        createUser(acmeOrg, engDept, "Owner Requester", "owner@acme-authz.test", RoleName.REQUESTER, true);
        createUser(acmeOrg, engDept, "Other Requester", "otherreq@acme-authz.test", RoleName.REQUESTER, true);
        createUser(betaOrg, betaDept, "Beta Admin", "admin@beta-authz.test", RoleName.ADMIN, true);

        adminToken = login("admin@acme-authz.test");
        managerToken = login("manager@acme-authz.test");
        assignedApproverToken = login("assigned@acme-authz.test");
        otherApproverToken = login("other@acme-authz.test");
        requesterToken = login("owner@acme-authz.test");
        otherRequesterToken = login("otherreq@acme-authz.test");
        betaAdminToken = login("admin@beta-authz.test");
    }

    @Test
    void f02_taskApprovalDetails_enforcesAssignmentAndHidesInternalNotes() throws Exception {
        UUID wfId = createSingleStepWorkflow(adminToken, "F02 WF");
        MvcResult created = submitRequest(requesterToken, wfId, "F02 Request");
        UUID requestId = extractId(created);
        UUID taskId = extractFirstTaskId(created);

        // Create a second request+task where approver will APPROVE with internalOnly=true (recorded as internal).
        MvcResult created2 = submitRequest(requesterToken, wfId, "F02 Internal");
        UUID task2Id = extractFirstTaskId(created2);
        mockMvc.perform(post("/api/v1/tasks/" + task2Id + "/approve")
                .header("Authorization", "Bearer " + assignedApproverToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new com.flowforge.approval.dto.ApproveTaskRequest("internal-only note", true))))
            .andExpect(status().isOk());

        // Assigned approver can view details and sees internal decision.
        mockMvc.perform(get("/api/v1/tasks/" + task2Id + "/approval-details")
                .header("Authorization", "Bearer " + assignedApproverToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.taskId").value(task2Id.toString()))
            .andExpect(jsonPath("$.data.decisions", hasSize(1)));

        // Request owner (legitimate) can view details but must NOT see internal-only decisions.
        mockMvc.perform(get("/api/v1/tasks/" + task2Id + "/approval-details")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.taskId").value(task2Id.toString()))
            .andExpect(jsonPath("$.data.decisions", hasSize(0)));

        // Admin (authorized privileged) can view.
        mockMvc.perform(get("/api/v1/tasks/" + task2Id + "/approval-details")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.decisions", hasSize(1)));

        // Unassigned approver (same org) cannot view.
        mockMvc.perform(get("/api/v1/tasks/" + taskId + "/approval-details")
                .header("Authorization", "Bearer " + otherApproverToken))
            .andExpect(status().isForbidden());

        // Unrelated requester cannot view.
        mockMvc.perform(get("/api/v1/tasks/" + taskId + "/approval-details")
                .header("Authorization", "Bearer " + otherRequesterToken))
            .andExpect(status().isForbidden());

        // Cross-organization access denied (not found in org scope).
        mockMvc.perform(get("/api/v1/tasks/" + taskId + "/approval-details")
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());

        // sanity: request still exists for owner
        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk());
    }

    @Test
    void f03_requestRevisions_enforcesOwnerOrAssignedApprover() throws Exception {
        UUID wfId = createSingleStepWorkflow(adminToken, "F03 WF");
        MvcResult created = submitRequest(requesterToken, wfId, "F03 Request");
        UUID requestId = extractId(created);
        UUID taskId = extractFirstTaskId(created);

        // create a revision by send-back + resubmit
        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/send-back")
                .header("Authorization", "Bearer " + assignedApproverToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new com.flowforge.approval.dto.SendBackRequest("Fix it", "more detail"))))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/requests/" + requestId + "/resubmit")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new com.flowforge.approval.dto.ResubmitRequestDto(Map.of("reason", "fixed"), "done"))))
            .andExpect(status().isOk());

        // Owner can access.
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/revisions")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(2)));

        // Assigned approver can access (has real assignment on this request).
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/revisions")
                .header("Authorization", "Bearer " + assignedApproverToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].formData.reason").exists());

        // Admin can access.
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/revisions")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());

        // Unrelated requester cannot access another user's revision history.
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/revisions")
                .header("Authorization", "Bearer " + otherRequesterToken))
            .andExpect(status().isForbidden());

        // Unassigned approver cannot access another request's revision history.
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/revisions")
                .header("Authorization", "Bearer " + otherApproverToken))
            .andExpect(status().isForbidden());

        // Cross-organization access is denied.
        mockMvc.perform(get("/api/v1/requests/" + requestId + "/revisions")
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());
    }

    @Test
    void f04_approverCannotViewUnrelatedRequestEvenIfOtherTasksExistInOrg() throws Exception {
        UUID wfId = createSingleStepWorkflow(adminToken, "F04 WF");
        MvcResult created = submitRequest(requesterToken, wfId, "F04 Request");
        UUID requestId = extractId(created);

        // Assigned approver can view their authorized request.
        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + assignedApproverToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(requestId.toString()));

        // Request owner retains legitimate access.
        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk());

        // Authorized ADMIN/MANAGER access remains functional.
        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk());

        // Unassigned approver cannot view unrelated request (same org has tasks, but not for them).
        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + otherApproverToken))
            .andExpect(status().isForbidden());

        // Cross-organization access is denied.
        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());
    }

    // ---- helpers ----

    private UUID createSingleStepWorkflow(String token, String name) throws Exception {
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
                    AssigneeType.USER, RoleName.APPROVER, assignedApprover.getId(), null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 120),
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

    private @NonNull String toJson(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
