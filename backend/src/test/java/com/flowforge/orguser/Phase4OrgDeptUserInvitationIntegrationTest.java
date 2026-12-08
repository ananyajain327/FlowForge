package com.flowforge.orguser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.common.util.NullSafe;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.invitation.Invitation;
import com.flowforge.invitation.InvitationRepository;
import com.flowforge.invitation.InvitationStatus;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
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
class Phase4OrgDeptUserInvitationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private InvitationRepository invitationRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void organizationCrudAuthorizationAndMultiTenantIsolation() throws Exception {
        Organization orgA = createOrg("Org Alpha", "org-alpha-" + shortId());
        Organization orgB = createOrg("Org Beta", "org-beta-" + shortId());

        createUser(orgA, null, "Alpha Admin", "alpha.admin@example.com", RoleName.ADMIN, true);
        createUser(orgA, null, "Alpha Requester", "alpha.req@example.com", RoleName.REQUESTER, true);
        createUser(orgB, null, "Beta Admin", "beta.admin@example.com", RoleName.ADMIN, true);

        String alphaAdminToken = login("alpha.admin@example.com");
        String alphaReqToken = login("alpha.req@example.com");

        // Unauthenticated requests are rejected
        mockMvc.perform(get("/api/v1/organizations/me"))
                .andExpect(status().isUnauthorized());

        // Normal user can read own organization
        mockMvc.perform(get("/api/v1/organizations/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alphaReqToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(orgA.getId().toString()))
                .andExpect(jsonPath("$.data.name").value("Org Alpha"));

        // Non-admin cannot create or update organization
        mockMvc.perform(post("/api/v1/organizations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alphaReqToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("name", "Forbidden Org"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/organizations/" + orgA.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alphaReqToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("name", "Hacked Name"))))
                .andExpect(status().isForbidden());

        // Admin can create an organization and duplicate slug is rejected
        String uniqueSlug = "gamma-" + shortId();
        mockMvc.perform(post("/api/v1/organizations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alphaAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "name", "Org Gamma",
                        "slug", uniqueSlug,
                        "contactEmail", "hello@gamma.example.com",
                        "industry", "Technology"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.slug").value(uniqueSlug))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        mockMvc.perform(post("/api/v1/organizations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alphaAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("name", "Org Gamma 2", "slug", uniqueSlug))))
                .andExpect(status().isConflict());

        // Admin can update own organization
        mockMvc.perform(put("/api/v1/organizations/" + orgA.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alphaAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "name", "Org Alpha Updated",
                        "description", "Updated description",
                        "contactEmail", "ops@alpha.example.com",
                        "contactPhone", "+1-555-0100",
                        "industry", "Education"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Org Alpha Updated"))
                .andExpect(jsonPath("$.data.contactEmail").value("ops@alpha.example.com"))
                .andExpect(jsonPath("$.data.industry").value("Education"));

        // Cross-tenant access and update must be forbidden even for ADMIN of Org A
        mockMvc.perform(get("/api/v1/organizations/" + orgB.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alphaAdminToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/organizations/" + orgB.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + alphaAdminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("name", "Tampered Beta"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void departmentCrudDuplicateValidationStatsAndCrossTenantIsolation() throws Exception {
        Organization orgA = createOrg("Dept Org A", "dept-a-" + shortId());
        Organization orgB = createOrg("Dept Org B", "dept-b-" + shortId());

        User adminA = createUser(orgA, null, "Admin A", "dadmin.a@example.com", RoleName.ADMIN, true);
        User managerA = createUser(orgA, null, "Manager A", "dmanager.a@example.com", RoleName.MANAGER, true);
        User requesterA = createUser(orgA, null, "Requester A", "dreq.a@example.com", RoleName.REQUESTER, true);
        User externalUserB = createUser(orgB, null, "External B", "duser.b@example.com", RoleName.ADMIN, true);

        String adminToken = login("dadmin.a@example.com");
        String managerToken = login("dmanager.a@example.com");
        String reqToken = login("dreq.a@example.com");

        // Admin creates department with manager
        MvcResult createRes = mockMvc.perform(post("/api/v1/departments")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "name", "Computer Science",
                        "code", "CSE",
                        "description", "Engineering dept",
                        "managerUserId", managerA.getId().toString()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Computer Science"))
                .andExpect(jsonPath("$.data.code").value("CSE"))
                .andExpect(jsonPath("$.data.managerUserId").value(managerA.getId().toString()))
                .andReturn();

        String deptId = extractData(createRes).path("id").asText();

        // Duplicate name or code in same org rejected
        mockMvc.perform(post("/api/v1/departments")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("name", "computer science", "code", "CSE2"))))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/departments")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("name", "Other Dept", "code", "cse"))))
                .andExpect(status().isConflict());

        // Cross-org manager assignment rejected
        mockMvc.perform(post("/api/v1/departments")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "name", "Finance",
                        "code", "FIN",
                        "managerUserId", externalUserB.getId().toString()))))
                .andExpect(status().isNotFound());

        // Same department name allowed in a different organization
        String orgBToken = login("duser.b@example.com");
        mockMvc.perform(post("/api/v1/departments")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgBToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("name", "Computer Science", "code", "CSE"))))
                .andExpect(status().isCreated());

        // Assign user to department and verify stats + search + pagination
        Department deptEntity = departmentRepository.findById(NullSafe.uuid(UUID.fromString(deptId))).orElseThrow();
        requesterA.setDepartment(deptEntity);
        userRepository.saveAndFlush(requesterA);

        mockMvc.perform(get("/api/v1/departments")
                .param("search", "comp")
                .param("status", "ACTIVE")
                .param("page", "0")
                .param("size", "5")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + reqToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].userCount").value(1));

        mockMvc.perform(get("/api/v1/departments/" + deptId + "/stats")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + reqToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalUsers").value(1))
                .andExpect(jsonPath("$.data.activeUsers").value(1));

        // Permitted manager can view department users & update own department
        // description, but cannot reassign manager
        mockMvc.perform(get("/api/v1/departments/" + deptId + "/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        mockMvc.perform(get("/api/v1/departments/" + deptId + "/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + reqToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/departments/" + deptId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "name", "Computer Science",
                        "code", "CSE",
                        "description", "Updated by assigned manager",
                        "managerUserId", adminA.getId().toString()))))
                .andExpect(status().isForbidden());

        // Admin deactivates department, requester cannot deactivate
        mockMvc.perform(patch("/api/v1/departments/" + deptId + "/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + reqToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("status", "INACTIVE"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/departments/" + deptId + "/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("status", "INACTIVE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("INACTIVE"));

        // Cross-tenant department read returns 404
        mockMvc.perform(get("/api/v1/departments/" + deptId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgBToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void userManagementFiltersRoleRestrictionsManagerScopeAndCrossTenantPrevention() throws Exception {
        Organization orgA = createOrg("User Org A", "uorg-a-" + shortId());
        Organization orgB = createOrg("User Org B", "uorg-b-" + shortId());

        Department deptEng = createDept(orgA, "Engineering", "ENG", null);
        Department deptHr = createDept(orgA, "Human Resources", "HR", null);

        User adminA = createUser(orgA, deptEng, "Alice Admin", "ualice@example.com", RoleName.ADMIN, true);
        User managerEng = createUser(orgA, deptEng, "Bob Manager", "ubob@example.com", RoleName.MANAGER, true);
        deptEng.setManager(managerEng);
        departmentRepository.saveAndFlush(deptEng);

        User approverEng = createUser(orgA, deptEng, "Cara Approver", "ucara@example.com", RoleName.APPROVER, true);
        User requesterHr = createUser(orgA, deptHr, "Dan Requester", "udan@example.com", RoleName.REQUESTER, true);
        User externalB = createUser(orgB, null, "Eve External", "ueve@example.com", RoleName.ADMIN, true);

        String adminToken = login("ualice@example.com");
        String managerToken = login("ubob@example.com");
        String requesterToken = login("udan@example.com");

        // Admin search & filter by role and department; never exposes passwordHash
        mockMvc.perform(get("/api/v1/users")
                .param("search", "cara")
                .param("role", "APPROVER")
                .param("departmentId", deptEng.getId().toString())
                .param("status", "ACTIVE")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].email").value("ucara@example.com"))
                .andExpect(jsonPath("$.data.items[0].passwordHash").doesNotExist());

        // Requester cannot list users
        mockMvc.perform(get("/api/v1/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + requesterToken))
                .andExpect(status().isForbidden());

        // Manager only sees Engineering users and is blocked from querying HR
        // department
        mockMvc.perform(get("/api/v1/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3));

        mockMvc.perform(get("/api/v1/users")
                .param("departmentId", deptHr.getId().toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/users/" + requesterHr.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isForbidden());

        // Admin cannot change own roles or deactivate self
        mockMvc.perform(patch("/api/v1/users/" + adminA.getId() + "/roles")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("roles", List.of("REQUESTER")))))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/users/" + adminA.getId() + "/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("active", false))))
                .andExpect(status().isBadRequest());

        // Manager cannot assign roles or update users
        mockMvc.perform(patch("/api/v1/users/" + approverEng.getId() + "/roles")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("roles", List.of("ADMIN")))))
                .andExpect(status().isForbidden());

        // Admin reassigns department and roles on another org user
        mockMvc.perform(patch("/api/v1/users/" + requesterHr.getId() + "/department")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("departmentId", deptEng.getId().toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.departmentId").value(deptEng.getId().toString()));

        mockMvc.perform(patch("/api/v1/users/" + approverEng.getId() + "/roles")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("roles", List.of("APPROVER", "MANAGER")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles.length()").value(2));

        // Cross-tenant user access returns 404
        mockMvc.perform(get("/api/v1/users/" + externalB.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void invitationLifecycleExpiryRevocationAndAdminRestriction() throws Exception {
        Organization orgA = createOrg("Invite Org", "inv-org-" + shortId());
        Organization orgB = createOrg("Other Invite Org", "inv-org-b-" + shortId());
        Department deptA = createDept(orgA, "Operations", "OPS", null);

        User adminA = createUser(orgA, deptA, "Invite Admin", "inv.admin@example.com", RoleName.ADMIN, true);
        createUser(orgB, null, "Other Admin", "inv.other@example.com", RoleName.ADMIN, true);
        String adminToken = login("inv.admin@example.com");
        String otherAdminToken = login("inv.other@example.com");

        // Inviting ADMIN role is blocked unless explicitly authorized
        mockMvc.perform(post("/api/v1/invitations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "email", "new.admin@example.com",
                        "role", "ADMIN"))))
                .andExpect(status().isForbidden());

        // Create invitation for APPROVER in deptA
        MvcResult createInvite = mockMvc.perform(post("/api/v1/invitations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "email", "New.Member@Example.com",
                        "departmentId", deptA.getId().toString(),
                        "role", "APPROVER"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.email").value("new.member@example.com"))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.deliveryMode").value("DEV_PREVIEW"))
                .andExpect(jsonPath("$.data.devInvitationToken").isNotEmpty())
                .andReturn();

        JsonNode inviteData = extractData(createInvite);
        String inviteId = inviteData.path("id").asText();
        String rawToken = inviteData.path("devInvitationToken").asText();

        // Duplicate active invitation rejected
        mockMvc.perform(post("/api/v1/invitations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "email", "new.member@example.com",
                        "role", "REQUESTER"))))
                .andExpect(status().isConflict());

        // Public validate returns valid preview
        mockMvc.perform(get("/api/v1/invitations/validate")
                .param("token", rawToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.valid").value(true))
                .andExpect(jsonPath("$.data.organizationName").value("Invite Org"))
                .andExpect(jsonPath("$.data.departmentName").value("Operations"))
                .andExpect(jsonPath("$.data.role").value("APPROVER"));

        // Dashboard reflects pending invitation
        mockMvc.perform(get("/api/v1/organizations/me/dashboard")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalUsers").value(1))
                .andExpect(jsonPath("$.data.pendingInvitations").value(1))
                .andExpect(jsonPath("$.data.totalDepartments").value(1));

        // Cross-tenant revocation blocked (404)
        mockMvc.perform(delete("/api/v1/invitations/" + inviteId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherAdminToken))
                .andExpect(status().isNotFound());

        // Accept invitation creates user in orgA + deptA with APPROVER role
        mockMvc.perform(post("/api/v1/invitations/accept")
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "token", rawToken,
                        "fullName", "New Member",
                        "password", "StrongPass123",
                        "confirmPassword", "StrongPass123"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.user.organizationId").value(orgA.getId().toString()))
                .andExpect(jsonPath("$.data.user.departmentId").value(deptA.getId().toString()))
                .andExpect(jsonPath("$.data.user.roles[0]").value("APPROVER"));

        // Re-accepting accepted invitation returns conflict
        mockMvc.perform(post("/api/v1/invitations/accept")
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "token", rawToken,
                        "fullName", "New Member",
                        "password", "StrongPass123",
                        "confirmPassword", "StrongPass123"))))
                .andExpect(status().isConflict());

        // Test revocation flow
        MvcResult revokeTargetRes = mockMvc.perform(post("/api/v1/invitations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(Map.of("email", "revoked@example.com", "role", "REQUESTER"))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode revokeNode = extractData(revokeTargetRes);
        String revokeId = revokeNode.path("id").asText();
        String revokeRawToken = revokeNode.path("devInvitationToken").asText();

        mockMvc.perform(delete("/api/v1/invitations/" + revokeId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REVOKED"));

        mockMvc.perform(post("/api/v1/invitations/accept")
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "token", revokeRawToken,
                        "fullName", "Revoked User",
                        "password", "StrongPass123",
                        "confirmPassword", "StrongPass123"))))
                .andExpect(status().isBadRequest());

        // Test expired invitation
        Role reqRole = roleRepository.findByName(RoleName.REQUESTER).orElseThrow();
        String expiredRawToken = "expired-test-token-" + shortId();
        Invitation expiredInvite = new Invitation();
        expiredInvite.setOrganization(orgA);
        expiredInvite.setRole(reqRole);
        expiredInvite.setInvitedBy(adminA);
        expiredInvite.setEmail("expired@example.com");
        expiredInvite.setTokenHash(sha256Hex(expiredRawToken));
        expiredInvite.setStatus(InvitationStatus.PENDING);
        expiredInvite.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
        invitationRepository.saveAndFlush(expiredInvite);

        mockMvc.perform(get("/api/v1/invitations/validate")
                .param("token", expiredRawToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.valid").value(false))
                .andExpect(jsonPath("$.data.status").value("EXPIRED"));

        mockMvc.perform(post("/api/v1/invitations/accept")
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                        "token", expiredRawToken,
                        "fullName", "Expired User",
                        "password", "StrongPass123",
                        "confirmPassword", "StrongPass123"))))
                .andExpect(status().isBadRequest());

        assertThat(userRepository.findByEmailIgnoreCase("expired@example.com")).isEmpty();
    }

    private Organization createOrg(String name, String slug) {
        Organization org = new Organization();
        org.setName(name);
        org.setSlug(slug);
        org.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.saveAndFlush(org);
    }

    private Department createDept(Organization org, String name, String code, User manager) {
        Department dept = new Department();
        dept.setOrganization(org);
        dept.setName(name);
        dept.setCode(code);
        dept.setManager(manager);
        dept.setStatus(DepartmentStatus.ACTIVE);
        return departmentRepository.saveAndFlush(dept);
    }

    private User createUser(
            Organization org,
            Department dept,
            String fullName,
            String email,
            RoleName roleName,
            boolean active) {
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User user = new User();
        user.setOrganization(org);
        user.setDepartment(dept);
        user.setFullName(fullName);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("StrongPass123"));
        user.setActive(active);
        user.getRoles().add(role);
        return userRepository.saveAndFlush(user);
    }

    private String login(String email) throws Exception {
        Map<String, String> body = new HashMap<>();
        body.put("email", email);
        body.put("password", "StrongPass123");
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(jsonMediaType())
                .content(toJson(body)))
                .andExpect(status().isOk())
                .andReturn();
        return extractData(result).path("accessToken").asText();
    }

    private JsonNode extractData(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static String sha256Hex(String raw) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
    }

    @SuppressWarnings("null")
    private static @NonNull MediaType jsonMediaType() {
        return MediaType.APPLICATION_JSON;
    }

    @SuppressWarnings("null")
    private @NonNull String toJson(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

}
