package com.flowforge.workflow;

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
import org.springframework.lang.NonNull;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class Phase16VersioningIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private Organization org;
    private Organization otherOrg;
    private Department dept;
    private User approver;
    private String adminToken;
    private String requesterToken;
    private String otherAdminToken;

    @BeforeEach
    void setUp() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        org = createOrg("Ver Org " + suffix);
        otherOrg = createOrg("Other Ver Org " + suffix);
        dept = createDept(org, "Ops " + suffix, "OPS" + suffix);

        User admin = createUser(org, dept, "Admin", "admin-" + suffix + "@ver.test", RoleName.ADMIN);
        approver = createUser(org, dept, "Approver", "app-" + suffix + "@ver.test", RoleName.APPROVER);
        User requester = createUser(org, dept, "Requester", "req-" + suffix + "@ver.test", RoleName.REQUESTER);
        User otherAdmin = createUser(otherOrg, null, "Other Admin", "other-" + suffix + "@ver.test", RoleName.ADMIN);

        adminToken = login(admin.getEmail());
        requesterToken = login(requester.getEmail());
        otherAdminToken = login(otherAdmin.getEmail());
    }

    @Test
    void compareAndRollbackVersionsShouldPreserveInFlightInstancesAndEnforceRbac() throws Exception {
        // 1. Create and publish v1
        WorkflowRequest v1Req = new WorkflowRequest(
            "Versioned Leave",
            null,
            "v1 description",
            "HR",
            new SlaConfigDto(24, 6, true),
            new FormDefinitionDto(null, "Leave Form", "v1", List.of(
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 0)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "mgr_approve", "Manager Approval", null, StepType.APPROVAL, 1,
                    AssigneeType.USER, RoleName.APPROVER, approver.getId(), null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 120),
                new WorkflowStepDto(null, "end", "Completed", null, StepType.END, 2, null, null, null, null, null, null, true, true, null, 0, 240)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "mgr_approve", "Submit", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "mgr_approve", "end", "Approve", TransitionRouteType.NEXT, null, 1)
            )
        );

        MvcResult createRes = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonType())
                .content(json(v1Req)))
            .andExpect(status().isCreated())
            .andReturn();
        String wfId = readJson(createRes).path("data").path("id").asText();

        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());

        // 2. Submit an in-flight request against v1
        MvcResult reqRes = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonType())
                .content(json(new CreateRequestDto(
                    UUID.fromString(wfId), dept.getId(), "Annual Leave", "Pinned to v1",
                    Map.of("reason", "Family trip"), false, null
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.versionNumber").value(1))
            .andReturn();
        String inFlightReqId = readJson(reqRes).path("data").path("id").asText();

        // 3. Update to v2 (add step, add field, change SLA target to 48h) and publish v2
        WorkflowRequest v2Req = new WorkflowRequest(
            "Versioned Leave",
            null,
            "v2 description",
            "HR",
            new SlaConfigDto(48, 12, true),
            new FormDefinitionDto(null, "Leave Form", "v2", List.of(
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 0),
                new FormFieldDto(null, "days", "Days", FormFieldType.NUMBER, null, null, null, true, List.of(), null, 1)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "mgr_approve", "Manager Approval", null, StepType.APPROVAL, 1,
                    AssigneeType.USER, RoleName.APPROVER, approver.getId(), null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 120),
                new WorkflowStepDto(null, "hr_approve", "HR Approval", null, StepType.APPROVAL, 2,
                    AssigneeType.USER, RoleName.APPROVER, approver.getId(), null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 240),
                new WorkflowStepDto(null, "end", "Completed", null, StepType.END, 3, null, null, null, null, null, null, true, true, null, 0, 360)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "mgr_approve", "Submit", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "mgr_approve", "hr_approve", "Escalate to HR", TransitionRouteType.NEXT, null, 1),
                new WorkflowTransitionDto(null, "hr_approve", "end", "Approve", TransitionRouteType.NEXT, null, 2)
            )
        );

        mockMvc.perform(put("/api/v1/workflows/" + wfId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonType())
                .content(json(v2Req)))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.publishedVersionNumber").value(2));

        // 4. Compare v1 -> v2
        mockMvc.perform(get("/api/v1/workflows/" + wfId + "/versions/compare?fromVersion=1&toVersion=2")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.stepsAdded.length()").value(1))
            .andExpect(jsonPath("$.data.fieldsAdded.length()").value(1))
            .andExpect(jsonPath("$.data.slaChanges.length()").value(2))
            .andExpect(jsonPath("$.data.summary").isNotEmpty());

        // 5. RBAC & tenant isolation on rollback/compare
        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/versions/1/rollback")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/workflows/" + wfId + "/versions/compare?fromVersion=1&toVersion=2")
                .header("Authorization", "Bearer " + otherAdminToken))
            .andExpect(status().isNotFound());

        // 6. Rollback to v1 -> publishes v3 with v1's configuration
        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/versions/1/rollback")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.publishedVersionNumber").value(3))
            .andExpect(jsonPath("$.data.activeVersion.steps.length()").value(3))
            .andExpect(jsonPath("$.data.activeVersion.form.fields.length()").value(1))
            .andExpect(jsonPath("$.data.activeVersion.slaConfig.defaultTargetHours").value(24));

        // 7. In-flight request continues using its original published version (v1)
        mockMvc.perform(get("/api/v1/requests/" + inFlightReqId)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.versionNumber").value(1));
    }

    private Organization createOrg(String name) {
        Organization o = new Organization();
        o.setName(name);
        o.setSlug("ver-" + UUID.randomUUID().toString().substring(0, 6));
        o.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.save(o);
    }

    private Department createDept(Organization org, String name, String code) {
        Department d = new Department();
        d.setOrganization(org);
        d.setName(name);
        d.setCode(code);
        d.setStatus(DepartmentStatus.ACTIVE);
        return departmentRepository.save(d);
    }

    private User createUser(Organization org, Department dept, String name, String email, RoleName roleName) {
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User u = new User();
        u.setOrganization(org);
        u.setDepartment(dept);
        u.setFullName(name);
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        u.setActive(true);
        u.setRoles(new HashSet<>(Set.of(role)));
        return userRepository.save(u);
    }

    private String login(String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(jsonType())
                .content(json(Map.of("email", email, "password", TEST_PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        return readJson(res).path("data").path("accessToken").asText();
    }

    private JsonNode readJson(MvcResult res) throws Exception {
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    @NonNull
    private String json(Object payload) throws Exception {
        return Objects.requireNonNull(objectMapper.writeValueAsString(payload));
    }

    @NonNull
    private MediaType jsonType() {
        return Objects.requireNonNull(MediaType.APPLICATION_JSON);
    }
}
