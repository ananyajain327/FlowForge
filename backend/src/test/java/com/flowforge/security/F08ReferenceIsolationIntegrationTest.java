package com.flowforge.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.approval.dto.DelegateTaskRequest;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.sla.SlaDurationUnit;
import com.flowforge.sla.dto.EscalationRuleDto;
import com.flowforge.sla.dto.SlaPolicyRequest;
import com.flowforge.task.dto.AssignTaskRequest;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class F08ReferenceIsolationIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private Organization orgA;
    private Organization orgB;
    private Department deptA;
    private Department deptB;
    private User adminA;
    private User adminB;
    private User approverA;
    private User requesterA;
    private User otherRequesterA;
    private String adminAToken;
    private String adminBToken;
    private String approverAToken;
    private String requesterAToken;
    private String otherRequesterAToken;

    @BeforeEach
    void setUp() throws Exception {
        orgA = createOrganization("F08 Org A", "f08-org-a-" + shortId());
        orgB = createOrganization("F08 Org B", "f08-org-b-" + shortId());
        deptA = createDepartment(orgA, "Engineering", "ENG");
        deptB = createDepartment(orgB, "HR", "HR");
        adminA = createUser(orgA, deptA, "Admin A", "f08-admin-a@example.com", RoleName.ADMIN);
        adminB = createUser(orgB, deptB, "Admin B", "f08-admin-b@example.com", RoleName.ADMIN);
        approverA = createUser(orgA, deptA, "Approver A", "f08-approver-a@example.com", RoleName.APPROVER);
        requesterA = createUser(orgA, deptA, "Requester A", "f08-requester-a@example.com", RoleName.REQUESTER);
        otherRequesterA = createUser(orgA, deptA, "Requester A2", "f08-requester-a2@example.com", RoleName.REQUESTER);
        adminAToken = login("f08-admin-a@example.com");
        adminBToken = login("f08-admin-b@example.com");
        approverAToken = login("f08-approver-a@example.com");
        requesterAToken = login("f08-requester-a@example.com");
        otherRequesterAToken = login("f08-requester-a2@example.com");
    }

    @Test
    void missingAndCrossOrgWorkflowStepReferencesReturn404WithoutLeak() throws Exception {
        WorkflowIds wfA = createPublishedWorkflow(adminAToken, "F08 WF A");
        UUID missingStepId = UUID.randomUUID();

        SlaPolicyRequest missingStep = new SlaPolicyRequest(
            "Missing step", null, wfA.workflowId(), missingStepId,
            24, SlaDurationUnit.HOURS, 75, Map.of(), false, 1, null, List.of()
        );
        mockMvc.perform(post("/api/v1/sla/policies")
                .header("Authorization", "Bearer " + adminAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(missingStep)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("Workflow step not found in your organization"))
            .andExpect(jsonPath("$.message", not(containsString(orgB.getId().toString()))));

        SlaPolicyRequest crossOrgStep = new SlaPolicyRequest(
            "Cross-org step", null, null, wfA.stepId(),
            24, SlaDurationUnit.HOURS, 75, Map.of(), false, 1, null, List.of()
        );
        mockMvc.perform(post("/api/v1/sla/policies")
                .header("Authorization", "Bearer " + adminBToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(crossOrgStep)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("Workflow step not found in your organization"))
            .andExpect(jsonPath("$.message", not(containsString(orgA.getName()))));

        SlaPolicyRequest crossOrgWorkflow = new SlaPolicyRequest(
            "Cross-org workflow", null, wfA.workflowId(), null,
            24, SlaDurationUnit.HOURS, 75, Map.of(), false, 1, null, List.of()
        );
        mockMvc.perform(post("/api/v1/sla/policies")
                .header("Authorization", "Bearer " + adminBToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(crossOrgWorkflow)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("Workflow not found in your organization"));
    }

    @Test
    void missingAndCrossOrgReferencedEntitiesReturn404() throws Exception {
        WorkflowIds wfA = createPublishedWorkflow(adminAToken, "F08 WF refs");

        CreateRequestDto missingDept = new CreateRequestDto(
            wfA.workflowId(), UUID.randomUUID(), "Bad dept", null,
            Map.of("reason", "x"), false, null
        );
        mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(missingDept)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("Department not found in your organization"));

        CreateRequestDto crossOrgDept = new CreateRequestDto(
            wfA.workflowId(), deptB.getId(), "Cross dept", null,
            Map.of("reason", "x"), false, null
        );
        mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(crossOrgDept)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"));

        MvcResult created = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateRequestDto(
                    wfA.workflowId(), deptA.getId(), "Valid", null,
                    Map.of("reason", "ok"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        UUID taskId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString())
            .path("data").path("tasks").get(0).path("id").asText());

        mockMvc.perform(patch("/api/v1/tasks/" + taskId + "/assign")
                .header("Authorization", "Bearer " + adminAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AssignTaskRequest("ASSIGN", adminB.getId(), "cross org"))))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("Target user not found in your organization"));

        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/delegate")
                .header("Authorization", "Bearer " + approverAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new DelegateTaskRequest(adminB.getId(), "cross org"))))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("Target user not found in your organization"));

        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/delegate")
                .header("Authorization", "Bearer " + approverAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new DelegateTaskRequest(UUID.randomUUID(), "missing"))))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"));

        SlaPolicyRequest crossOrgEscalationUser = new SlaPolicyRequest(
            "Bad escalation user", null, wfA.workflowId(), null,
            24, SlaDurationUnit.HOURS, 75, Map.of(), true, 1, null,
            List.of(new EscalationRuleDto(null, 1, 60, com.flowforge.sla.EscalationTargetType.SPECIFIC_USER, adminB.getId(), null, false))
        );
        mockMvc.perform(post("/api/v1/sla/policies")
                .header("Authorization", "Bearer " + adminAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(crossOrgEscalationUser)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("Escalation target user not found in organization"));
    }

    @Test
    void authorizationBoundariesPreserved() throws Exception {
        mockMvc.perform(get("/api/v1/organizations/" + orgB.getId())
                .header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isForbidden());

        WorkflowIds wfA = createPublishedWorkflow(adminAToken, "F08 WF authz");
        MvcResult created = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateRequestDto(
                    wfA.workflowId(), deptA.getId(), "Private", null, Map.of("reason", "ok"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        UUID requestId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString())
            .path("data").path("id").asText());

        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + otherRequesterAToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + adminBToken))
            .andExpect(status().isNotFound());
    }

    private WorkflowIds createPublishedWorkflow(String token, String name) throws Exception {
        String suffix = shortId();
        WorkflowRequest request = new WorkflowRequest(
            name + " " + suffix,
            "F08_" + suffix.toUpperCase(),
            "F08 workflow",
            "General",
            new SlaConfigDto(24, 8, true),
            new FormDefinitionDto(null, "Approval Form", "approval", List.of(
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 1)
            )),
            List.of(new WorkflowStepDto(
                null, "submit", "Submit", null, StepType.START, 1, null, null, null, null, null, null, false, false, Map.of(), 40, 40
            ), new WorkflowStepDto(
                null, "approval", "Manager Approval", "Manager review", StepType.APPROVAL, 2, AssigneeType.ROLE, RoleName.APPROVER,
                null, null, ApprovalPolicy.ANY_ONE, 24, true, true, Map.of(), 280, 40
            ), new WorkflowStepDto(
                null, "done", "Done", null, StepType.END, 3, null, null, null, null, null, null, false, false, Map.of(), 520, 40
            )),
            List.of(new WorkflowTransitionDto(null, "submit", "approval", "submit", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "approval", "done", "approve", TransitionRouteType.NEXT, null, 0))
        );

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        JsonNode data = objectMapper.readTree(created.getResponse().getContentAsString()).path("data");
        UUID workflowId = UUID.fromString(data.path("id").asText());

        MvcResult detail = mockMvc.perform(get("/api/v1/workflows/" + workflowId)
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode detailData = objectMapper.readTree(detail.getResponse().getContentAsString()).path("data");
        UUID stepId = null;
        for (JsonNode s : detailData.path("activeVersion").path("steps")) {
            if ("approval".equals(s.path("stepKey").asText())) {
                stepId = UUID.fromString(s.path("id").asText());
                break;
            }
        }
        if (stepId == null) {
            throw new IllegalStateException("Approval step not found in workflow detail: " + detailData);
        }

        mockMvc.perform(post("/api/v1/workflows/" + workflowId + "/publish")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"activate\":true}"))
            .andExpect(status().isOk());

        return new WorkflowIds(workflowId, stepId);
    }

    private Organization createOrganization(String name, String slug) {
        Organization org = new Organization();
        org.setName(name);
        org.setSlug(slug);
        org.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.save(Objects.requireNonNull(org));
    }

    private Department createDepartment(Organization org, String name, String code) {
        Department dept = new Department();
        dept.setOrganization(org);
        dept.setName(name);
        dept.setCode(code);
        dept.setStatus(DepartmentStatus.ACTIVE);
        return departmentRepository.save(Objects.requireNonNull(dept));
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
        return userRepository.save(Objects.requireNonNull(user));
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", TEST_PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("data").path("accessToken").asText();
    }

    private String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private record WorkflowIds(UUID workflowId, UUID stepId) {}
}
