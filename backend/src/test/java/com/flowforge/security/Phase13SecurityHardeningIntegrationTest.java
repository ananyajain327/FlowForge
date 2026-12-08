package com.flowforge.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.approval.dto.ApproveTaskRequest;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.notification.email.EmailDeliveryService;
import com.flowforge.notification.entity.EmailDeliveryJob;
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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.test.context.TestPropertySource(properties = "flowforge.mail.scheduler-enabled=false")
@Transactional
class Phase13SecurityHardeningIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";
    private static final String API_CSP =
        "default-src 'none'; base-uri 'none'; object-src 'none'; frame-ancestors 'none'; form-action 'none'";
    private static final String SWAGGER_CSP_SCRIPT = "script-src 'self' 'unsafe-inline'";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private AuthRateLimiter authRateLimiter;
    @Autowired private EmailDeliveryService emailDeliveryService;

    private Organization orgA;
    private Organization orgB;
    private Department deptA;
    private User adminA;
    private User approverA;
    private User requesterA;
    private User adminB;

    private String adminAToken;
    private String approverAToken;
    private String requesterAToken;
    private String adminBToken;

    @BeforeEach
    void setUp() throws Exception {
        authRateLimiter.clearAll();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        orgA = createOrg("Sec Org A " + suffix);
        orgB = createOrg("Sec Org B " + suffix);

        deptA = createDept(orgA, "Security Dept " + suffix, "SEC" + suffix);

        adminA = createUser(orgA, deptA, "Admin A", "admina-" + suffix + "@sec.test", RoleName.ADMIN);
        approverA = createUser(orgA, deptA, "Approver A", "appa-" + suffix + "@sec.test", RoleName.APPROVER);
        requesterA = createUser(orgA, deptA, "Requester A", "reqa-" + suffix + "@sec.test", RoleName.REQUESTER);
        adminB = createUser(orgB, null, "Admin B", "adminb-" + suffix + "@sec.test", RoleName.ADMIN);

        adminAToken = login(adminA.getEmail());
        approverAToken = login(approverA.getEmail());
        requesterAToken = login(requesterA.getEmail());
        adminBToken = login(adminB.getEmail());
    }

    @Test
    void securityHeadersRevocationDisabledAccountAndBruteForceRateLimitingShouldWork() throws Exception {
        // Security headers verified on authenticated API response (explicit directives)
        mockMvc.perform(get("/api/v1/users/me")
                .header("Authorization", "Bearer " + requesterAToken))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string("X-Frame-Options", "DENY"))
            .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
            .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=()"))
            .andExpect(header().string("Content-Security-Policy", API_CSP))
            .andExpect(header().doesNotExist("Strict-Transport-Security"))
            .andExpect(jsonPath("$.data.passwordHash").doesNotExist());

        // CORS preflight for frontend dev origin remains allowed with configured headers/methods
        mockMvc.perform(options("/api/v1/auth/login")
                .header("Origin", "http://localhost:3000")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "Authorization,Content-Type,Accept"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"))
            .andExpect(header().string("Access-Control-Allow-Methods", containsString("POST")))
            .andExpect(header().string("Access-Control-Allow-Headers", containsString("Authorization")));

        // Invalid token rejected
        mockMvc.perform(get("/api/v1/users/me")
                .header("Authorization", "Bearer invalid.jwt.token"))
            .andExpect(status().isUnauthorized());

        // Logout revokes token
        mockMvc.perform(post("/api/v1/auth/logout")
                .header("Authorization", "Bearer " + requesterAToken))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users/me")
                .header("Authorization", "Bearer " + requesterAToken))
            .andExpect(status().isUnauthorized());

        // Deactivated user cannot access protected endpoints even with valid token
        approverA.setActive(false);
        userRepository.saveAndFlush(approverA);
        mockMvc.perform(get("/api/v1/users/me")
                .header("Authorization", "Bearer " + approverAToken))
            .andExpect(status().isUnauthorized());

        // Auth brute-force rate limiting (IP bucket + identifier bucket; deterministic test limit)
        int originalLimit = authRateLimiter.getMaxAttemptsPerMinute();
        try {
            authRateLimiter.clearAll();
            authRateLimiter.setMaxAttemptsPerMinute(2);

            for (int i = 0; i < 2; i++) {
                mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(jsonType())
                        .content(json(Map.of("email", adminA.getEmail(), "password", "WrongPass@123"))))
                    .andExpect(status().isUnauthorized());
            }

            mockMvc.perform(post("/api/v1/auth/login")
                    .contentType(jsonType())
                    .content(json(Map.of("email", adminA.getEmail(), "password", "WrongPass@123"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.success").value(false));
        } finally {
            authRateLimiter.setMaxAttemptsPerMinute(originalLimit);
            authRateLimiter.clearAll();
        }
    }

    @Test
    void registrationAssignsWorkspaceOwnerAdminAndRbacBlocksUnauthorizedEndpoints() throws Exception {
        String regEmail = "newuser-" + UUID.randomUUID().toString().substring(0, 6) + "@sec.test";
        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(jsonType())
                .content(json(Map.of(
                    "fullName", "New User",
                    "email", regEmail,
                    "password", TEST_PASSWORD,
                    "confirmPassword", TEST_PASSWORD,
                    "organizationName", "New Workspace " + UUID.randomUUID().toString().substring(0, 6)
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.user.roles[0]").value("ADMIN"))
            .andReturn();
        String newToken = readJson(regRes).path("data").path("accessToken").asText();
        org.assertj.core.api.Assertions.assertThat(newToken).isNotBlank();

        // Requester blocked from privileged endpoints
        mockMvc.perform(post("/api/v1/departments")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(jsonType())
                .content(json(Map.of("name", "Rogue Dept", "code", "ROGUE"))))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/audit-logs")
                .header("Authorization", "Bearer " + requesterAToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/analytics/departments/performance")
                .header("Authorization", "Bearer " + requesterAToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/email-delivery/status")
                .header("Authorization", "Bearer " + requesterAToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/ai/usage/analytics")
                .header("Authorization", "Bearer " + requesterAToken))
            .andExpect(status().isForbidden());

        // Self-role modification and self-deactivation blocked
        mockMvc.perform(patch("/api/v1/users/" + adminA.getId() + "/roles")
                .header("Authorization", "Bearer " + adminAToken)
                .contentType(jsonType())
                .content(json(Map.of("roles", List.of("REQUESTER")))))
            .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/users/" + adminA.getId() + "/status")
                .header("Authorization", "Bearer " + adminAToken)
                .contentType(jsonType())
                .content(json(Map.of("active", false))))
            .andExpect(status().isBadRequest());
    }

    @Test
    void crossTenantIdorAccessMustBeDeniedAcrossAllModules() throws Exception {
        UUID wfId = createAndPublishWorkflow();
        MvcResult createReq = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(jsonType())
                .content(json(new CreateRequestDto(
                    wfId, deptA.getId(), "Tenant Request", "Testing isolation",
                    Map.of("reason", "Isolation"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        String reqId = readJson(createReq).path("data").path("id").asText();

        MvcResult tasksRes = mockMvc.perform(get("/api/v1/tasks/my-inbox")
                .header("Authorization", "Bearer " + approverAToken))
            .andExpect(status().isOk())
            .andReturn();
        String taskId = readJson(tasksRes).path("data").path("items").get(0).path("id").asText();

        // Org B admin cannot access Org A resources by ID
        mockMvc.perform(get("/api/v1/departments/" + deptA.getId())
                .header("Authorization", "Bearer " + adminBToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/users/" + requesterA.getId())
                .header("Authorization", "Bearer " + adminBToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/workflows/" + wfId)
                .header("Authorization", "Bearer " + adminBToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/requests/" + reqId)
                .header("Authorization", "Bearer " + adminBToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/tasks/" + taskId)
                .header("Authorization", "Bearer " + adminBToken))
            .andExpect(status().isNotFound());
    }

    @Test
    void workflowStateTransitionsValidationAndEmailHeaderSanitizationShouldHold() throws Exception {
        UUID wfId = createAndPublishWorkflow();
        MvcResult createReq = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(jsonType())
                .content(json(new CreateRequestDto(
                    wfId, deptA.getId(), "Approval Guard", "Double approve guard",
                    Map.of("reason", "Valid"), false, null
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        String reqId = readJson(createReq).path("data").path("id").asText();

        MvcResult tasksRes = mockMvc.perform(get("/api/v1/tasks/my-inbox")
                .header("Authorization", "Bearer " + approverAToken))
            .andExpect(status().isOk())
            .andReturn();
        String taskId = readJson(tasksRes).path("data").path("items").get(0).path("id").asText();

        // Approve once succeeds
        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/approve")
                .header("Authorization", "Bearer " + approverAToken)
                .contentType(jsonType())
                .content(json(new ApproveTaskRequest("Approved", true))))
            .andExpect(status().isOk());

        // Double approval rejected
        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/approve")
                .header("Authorization", "Bearer " + approverAToken)
                .contentType(jsonType())
                .content(json(new ApproveTaskRequest("Duplicate", true))))
            .andExpect(status().isBadRequest());

        // Cannot cancel completed request
        mockMvc.perform(post("/api/v1/requests/" + reqId + "/cancel")
                .header("Authorization", "Bearer " + requesterAToken))
            .andExpect(status().isBadRequest());

        // Malformed JSON does not expose stack traces
        String malformedBody = mockMvc.perform(post("/api/v1/departments")
                .header("Authorization", "Bearer " + adminAToken)
                .contentType(jsonType())
                .content("{bad-json"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("MALFORMED_JSON"))
            .andReturn().getResponse().getContentAsString();
        assertFalse(malformedBody.contains("Exception"));

        // Pagination clamped safely
        mockMvc.perform(get("/api/v1/departments?size=999")
                .header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.size").value(100));

        // Email header injection protection
        assertNull(emailDeliveryService.enqueueEmail(
            orgA.getId(), adminA.getId(), "attacker@test.com\r\nBcc:victim@test.com",
            "TEST", "Subject", "<p>Hi</p>", "Hi", "dedup-inj-1"
        ));
        EmailDeliveryJob safeJob = emailDeliveryService.enqueueEmail(
            orgA.getId(), adminA.getId(), adminA.getEmail(),
            "TEST", "Hello\r\nBcc:evil@test.com", "<p>Hi</p>", "Hi", "dedup-inj-2"
        );
        assertNotNull(safeJob);
        assertFalse(safeJob.getSubject().contains("\r") || safeJob.getSubject().contains("\n"));
        assertTrue(safeJob.getSubject().contains("Hello"));
    }

    @Test
    void withinOrgIdorUnknownRouteAndOrgScopedIdempotencyShouldBeEnforced() throws Exception {
        UUID wfId = createAndPublishWorkflow();
        String sharedIdemKey = "shared-idem-" + UUID.randomUUID().toString().substring(0, 6);

        // Org A requester submits a request assigned to approverA
        MvcResult createReq = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(jsonType())
                .content(json(new CreateRequestDto(
                    wfId, deptA.getId(), "Private Request", "Sensitive",
                    Map.of("reason", "Confidential"), false, sharedIdemKey
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        String reqId = readJson(createReq).path("data").path("id").asText();

        MvcResult tasksRes = mockMvc.perform(get("/api/v1/tasks/my-inbox")
                .header("Authorization", "Bearer " + approverAToken))
            .andExpect(status().isOk())
            .andReturn();
        String taskId = readJson(tasksRes).path("data").path("items").get(0).path("id").asText();

        // F-02 / F-03 / F-04: Another user / unassigned approver in SAME org cannot read request, revisions, or task approval details
        User otherReq = createUser(orgA, deptA, "Other Req", "otherreq-" + UUID.randomUUID().toString().substring(0, 6) + "@sec.test", RoleName.REQUESTER);
        User unassignedApp = createUser(orgA, deptA, "Other App", "otherapp-" + UUID.randomUUID().toString().substring(0, 6) + "@sec.test", RoleName.APPROVER);
        String otherReqToken = login(otherReq.getEmail());
        String unassignedAppToken = login(unassignedApp.getEmail());

        mockMvc.perform(get("/api/v1/tasks/" + taskId + "/approval-details")
                .header("Authorization", "Bearer " + otherReqToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/requests/" + reqId + "/revisions")
                .header("Authorization", "Bearer " + otherReqToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/requests/" + reqId)
                .header("Authorization", "Bearer " + unassignedAppToken))
            .andExpect(status().isForbidden());

        // F-08: Unknown API route returns 404 NOT_FOUND instead of 500
        mockMvc.perform(get("/api/v1/does-not-exist-xyz")
                .header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));

        // F-01: bootstrap-admin is disabled by default in multi-tenant mode
        mockMvc.perform(post("/api/v1/auth/bootstrap-admin")
                .contentType(jsonType())
                .content(json(Map.of(
                    "fullName", "Second Admin",
                    "email", "secondadmin-" + UUID.randomUUID().toString().substring(0, 6) + "@sec.test",
                    "password", TEST_PASSWORD,
                    "confirmPassword", TEST_PASSWORD,
                    "organizationName", "Blocked Org"
                ))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        // F-07: Same idempotencyKey in Org B does not collide with Org A
        WorkflowRequest wfB = new WorkflowRequest(
            "OrgB Flow", null, "OrgB", "GENERAL", new SlaConfigDto(24, 6, true),
            new FormDefinitionDto(null, "F", "F", List.of(
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 0)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "end", "Done", null, StepType.END, 1, null, null, null, null, null, null, true, true, null, 0, 120)
            ),
            List.of(new WorkflowTransitionDto(null, "start", "end", "Go", TransitionRouteType.NEXT, null, 0))
        );
        MvcResult wfBRes = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + adminBToken)
                .contentType(jsonType())
                .content(json(wfB)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID wfBId = UUID.fromString(readJson(wfBRes).path("data").path("id").asText());
        mockMvc.perform(post("/api/v1/workflows/" + wfBId + "/publish")
                .header("Authorization", "Bearer " + adminBToken))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + adminBToken)
                .contentType(jsonType())
                .content(json(new CreateRequestDto(
                    wfBId, null, "OrgB Req", "Same key",
                    Map.of("reason", "Valid"), false, sharedIdemKey
                ))))
            .andExpect(status().isCreated());
    }

    @Test
    void swaggerDocsRemainAvailableWithScopedRelaxedCspWhenEnabled() throws Exception {
        mockMvc.perform(get("/v3/api-docs").header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string("X-Frame-Options", "DENY"))
            .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
            .andExpect(header().string("Content-Security-Policy", containsString(SWAGGER_CSP_SCRIPT)))
            .andExpect(header().string("Content-Security-Policy", containsString("style-src 'self' 'unsafe-inline'")))
            .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
            .andExpect(header().string("Content-Security-Policy", not(containsString("default-src 'none'"))));

        mockMvc.perform(get("/swagger-ui/index.html").header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Security-Policy", containsString(SWAGGER_CSP_SCRIPT)));
    }

    private UUID createAndPublishWorkflow() throws Exception {
        WorkflowRequest req = new WorkflowRequest(
            "Sec Workflow " + UUID.randomUUID().toString().substring(0, 6),
            null,
            "Security test workflow",
            "GENERAL",
            new SlaConfigDto(24, 6, true),
            new FormDefinitionDto(null, "Form", "Submit", List.of(
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 0)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "approve", "Approver Review", null, StepType.APPROVAL, 1,
                    AssigneeType.USER, RoleName.APPROVER, approverA.getId(), null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 120),
                new WorkflowStepDto(null, "end", "Done", null, StepType.END, 2, null, null, null, null, null, null, true, true, null, 0, 240)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approve", "Submit", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "approve", "end", "Approve", TransitionRouteType.NEXT, null, 1)
            )
        );
        MvcResult res = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + adminAToken)
                .contentType(jsonType())
                .content(json(req)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID wfId = UUID.fromString(readJson(res).path("data").path("id").asText());
        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isOk());
        return wfId;
    }

    private Organization createOrg(String name) {
        Organization o = new Organization();
        o.setName(name);
        o.setSlug("sec-" + UUID.randomUUID().toString().substring(0, 6));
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
