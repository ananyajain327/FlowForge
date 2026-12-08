package com.flowforge.task;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class TaskDelegationCandidateIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private String acmeAdminToken;
    private String acmeRequesterToken;
    private String acmeApproverToken;
    private String betaAdminToken;
    private UUID acmeTaskId;
    private UUID acmeEngDeptId;
    private UUID acmeHrDeptId;
    private Organization acme;
    private Role adminRole;
    private Role approverRole;
    private Role managerRole;
    private Role requesterRole;

    @BeforeEach
    void setup() throws Exception {
        adminRole = ensureRole(RoleName.ADMIN);
        managerRole = ensureRole(RoleName.MANAGER);
        approverRole = ensureRole(RoleName.APPROVER);
        requesterRole = ensureRole(RoleName.REQUESTER);

        acme = new Organization();
        acme.setName("Acme Corp");
        acme.setSlug("acme-deleg-" + UUID.randomUUID().toString().substring(0, 8));
        acme.setStatus(OrganizationStatus.ACTIVE);
        acme = organizationRepository.save(Objects.requireNonNull(acme));

        Organization beta = new Organization();
        beta.setName("Beta Corp");
        beta.setSlug("beta-deleg-" + UUID.randomUUID().toString().substring(0, 8));
        beta.setStatus(OrganizationStatus.ACTIVE);
        beta = organizationRepository.save(Objects.requireNonNull(beta));

        Department eng = new Department();
        eng.setOrganization(acme);
        eng.setName("Engineering");
        eng.setCode("ENG");
        eng.setStatus(DepartmentStatus.ACTIVE);
        eng = departmentRepository.save(Objects.requireNonNull(eng));
        acmeEngDeptId = eng.getId();

        Department hr = new Department();
        hr.setOrganization(acme);
        hr.setName("HR");
        hr.setCode("HR");
        hr.setStatus(DepartmentStatus.ACTIVE);
        hr = departmentRepository.save(Objects.requireNonNull(hr));
        acmeHrDeptId = hr.getId();

        User acmeAdmin = createUser(acme, null, "Acme Admin", "admin@acme-deleg.test", Set.of(adminRole));
        User acmeManager = createUser(acme, eng, "Acme Manager", "manager@acme-deleg.test", Set.of(managerRole));
        createUser(acme, eng, "Acme Approver", "approver@acme-deleg.test", Set.of(approverRole));
        createUser(acme, eng, "Acme Approver Two", "approver2@acme-deleg.test", Set.of(approverRole));
        createUser(acme, hr, "HR Approver", "hrapprover@acme-deleg.test", Set.of(approverRole));
        User inactiveApprover = createUser(acme, eng, "Inactive Approver", "inactive@acme-deleg.test", Set.of(approverRole));
        inactiveApprover.setActive(false);
        userRepository.save(inactiveApprover);
        createUser(acme, eng, "Acme Requester", "requester@acme-deleg.test", Set.of(requesterRole));
        createUser(beta, null, "Beta Admin", "admin@beta-deleg.test", Set.of(adminRole));
        createUser(beta, null, "Beta Approver", "approver@beta-deleg.test", Set.of(approverRole));

        eng.setManager(acmeManager);
        departmentRepository.save(eng);

        acmeAdminToken = login("admin@acme-deleg.test");
        acmeRequesterToken = login("requester@acme-deleg.test");
        acmeApproverToken = login("approver@acme-deleg.test");
        betaAdminToken = login("admin@beta-deleg.test");

        UUID workflowId = createPublishedWorkflow(acmeAdminToken);
        UUID requestId = submitRequest(acmeRequesterToken, workflowId, "Laptop request");
        acmeTaskId = getFirstTaskId(acmeAdminToken, requestId);
    }

    @Test
    void delegationCandidatesAreScopedAndExcludeSelf() throws Exception {
        mockMvc.perform(get("/api/v1/tasks/" + acmeTaskId + "/delegation-candidates")
                .header("Authorization", "Bearer " + acmeApproverToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[*].email", hasItem("approver2@acme-deleg.test")))
            .andExpect(jsonPath("$.data[*].email", hasItem("admin@acme-deleg.test")))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("approver@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("inactive@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("approver@beta-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("requester@acme-deleg.test"))));
    }

    @Test
    void requesterCannotListDelegationCandidatesForUnrelatedTask() throws Exception {
        mockMvc.perform(get("/api/v1/tasks/" + acmeTaskId + "/delegation-candidates")
                .header("Authorization", "Bearer " + acmeRequesterToken))
            .andExpect(status().isForbidden());
    }

    @Test
    void crossTenantAdminCannotListDelegationCandidates() throws Exception {
        mockMvc.perform(get("/api/v1/tasks/" + acmeTaskId + "/delegation-candidates")
                .header("Authorization", "Bearer " + betaAdminToken))
            .andExpect(status().isNotFound());
    }

    @Test
    void nullRequiredRoleFallsBackConservativelyToAdmins() throws Exception {
        WorkflowRequest req = new WorkflowRequest(
            "Null role wf",
            "WF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
            "desc",
            "Category",
            new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(null, "Form", "desc", List.of(
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, null, null, 1)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 1, null, null, null, null, null, null, false, false, Map.of(), 10, 10),
                new WorkflowStepDto(null, "approve", "Approve", null, StepType.APPROVAL, 2, AssigneeType.USER, null, findUserId("approver@acme-deleg.test"), null, ApprovalPolicy.ANY_ONE, 24, true, true, Map.of(), 10, 20),
                new WorkflowStepDto(null, "end", "End", null, StepType.END, 3, null, null, null, null, null, null, false, false, Map.of(), 10, 30)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approve", "submit", TransitionRouteType.DEFAULT, null, 1),
                new WorkflowTransitionDto(null, "approve", "end", "approved", TransitionRouteType.DEFAULT, null, 1)
            )
        );

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID workflowId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).path("data").path("id").asText());
        mockMvc.perform(post("/api/v1/workflows/" + workflowId + "/publish")
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk());

        UUID requestId = submitRequest(acmeRequesterToken, workflowId, "Null role request");
        UUID taskId = getFirstTaskId(acmeAdminToken, requestId);

        mockMvc.perform(get("/api/v1/tasks/" + taskId + "/delegation-candidates")
                .header("Authorization", "Bearer " + acmeApproverToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[*].email", not(hasItem("approver@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("approver2@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("hrapprover@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("inactive@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("requester@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("approver@beta-deleg.test"))));
    }

    @Test
    void departmentScopedTaskReturnsOnlyDepartmentAndAdminCandidates() throws Exception {
        WorkflowRequest req = new WorkflowRequest(
            "Dept scoped wf",
            "WF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
            "desc",
            "Category",
            new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(null, "Form", "desc", List.of(
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, null, null, 1)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 1, null, null, null, null, null, null, false, false, Map.of(), 10, 10),
                new WorkflowStepDto(null, "approve", "Approve", null, StepType.APPROVAL, 2, AssigneeType.DEPARTMENT_MANAGER, RoleName.MANAGER, null, null, ApprovalPolicy.ANY_ONE, 24, true, true, Map.of(), 10, 20),
                new WorkflowStepDto(null, "end", "End", null, StepType.END, 3, null, null, null, null, null, null, false, false, Map.of(), 10, 30)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approve", "submit", TransitionRouteType.DEFAULT, null, 1),
                new WorkflowTransitionDto(null, "approve", "end", "approved", TransitionRouteType.DEFAULT, null, 1)
            )
        );

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + acmeAdminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID workflowId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).path("data").path("id").asText());
        mockMvc.perform(post("/api/v1/workflows/" + workflowId + "/publish")
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk());

        CreateRequestDto create = new CreateRequestDto(workflowId, acmeEngDeptId, "Dept scoped", "desc", Map.of("reason", "need it"), false, null);
        MvcResult result = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + acmeRequesterToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(create)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID requestId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText());
        UUID taskId = getFirstTaskId(acmeAdminToken, requestId);

        mockMvc.perform(get("/api/v1/tasks/" + taskId + "/delegation-candidates")
                .header("Authorization", "Bearer " + acmeAdminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[*].email", hasItem("manager@acme-deleg.test")))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("admin@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("hrmanager@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("hrapprover@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("requester@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("inactive@acme-deleg.test"))))
            .andExpect(jsonPath("$.data[*].email", not(hasItem("approver@beta-deleg.test"))));
    }

    private UUID createPublishedWorkflow(String token) throws Exception {
        WorkflowRequest req = new WorkflowRequest(
            "Leave Request",
            "WF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
            "desc",
            "Category",
            new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(null, "Form", "desc", List.of(
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, null, null, 1)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 1, null, null, null, null, null, null, false, false, Map.of(), 10, 10),
                new WorkflowStepDto(null, "approve", "Approve", null, StepType.APPROVAL, 2, AssigneeType.ROLE, RoleName.APPROVER, null, null, ApprovalPolicy.ANY_ONE, 24, true, true, Map.of(), 10, 20),
                new WorkflowStepDto(null, "end", "End", null, StepType.END, 3, null, null, null, null, null, null, false, false, Map.of(), 10, 30)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approve", "submit", TransitionRouteType.DEFAULT, null, 1),
                new WorkflowTransitionDto(null, "approve", "end", "approved", TransitionRouteType.DEFAULT, null, 1)
            )
        );

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID workflowId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).path("data").path("id").asText());

        mockMvc.perform(post("/api/v1/workflows/" + workflowId + "/publish")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());
        return workflowId;
    }

    private UUID submitRequest(String token, UUID workflowId, String title) throws Exception {
        CreateRequestDto create = new CreateRequestDto(workflowId, null, title, "desc", Map.of("reason", "need it"), false, null);
        MvcResult result = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(create)))
            .andExpect(status().isCreated())
            .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText());
    }

    private UUID getFirstTaskId(String token, UUID requestId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode tasks = objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("tasks");
        return UUID.fromString(tasks.get(0).path("id").asText());
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + TEST_PASSWORD + "\"}"))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("accessToken").asText();
    }

    private Role ensureRole(RoleName roleName) {
        return roleRepository.findByName(roleName).orElseGet(() -> {
            Role role = new Role();
            role.setName(roleName);
            return roleRepository.save(role);
        });
    }

    private User createUser(Organization org, Department dept, String fullName, String email, Set<Role> roles) {
        User user = new User();
        user.setOrganization(org);
        user.setDepartment(dept);
        user.setFullName(fullName);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        user.setActive(true);
        user.getRoles().addAll(roles);
        return userRepository.save(Objects.requireNonNull(user));
    }

    private UUID findUserId(String email) {
        return userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
    }
}





