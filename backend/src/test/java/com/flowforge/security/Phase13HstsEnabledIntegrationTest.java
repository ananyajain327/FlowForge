package com.flowforge.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
    "flowforge.mail.scheduler-enabled=false",
    "flowforge.security.hsts.enabled=true",
    "flowforge.security.hsts.max-age-seconds=31536000",
    "flowforge.security.hsts.include-subdomains=true"
})
@Transactional
class Phase13HstsEnabledIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Organization org = new Organization();
        org.setName("HSTS Org " + suffix);
        org.setSlug("hsts-" + suffix);
        org.setStatus(OrganizationStatus.ACTIVE);
        org = organizationRepository.save(org);

        Department dept = new Department();
        dept.setOrganization(org);
        dept.setName("Dept " + suffix);
        dept.setCode("HSTS" + suffix);
        dept.setStatus(DepartmentStatus.ACTIVE);
        dept = departmentRepository.save(dept);

        Role role = roleRepository.findByName(RoleName.ADMIN).orElseThrow();
        User admin = new User();
        admin.setOrganization(org);
        admin.setDepartment(dept);
        admin.setFullName("Admin HSTS");
        admin.setEmail("admin-hsts-" + suffix + "@sec.test");
        admin.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        admin.setActive(true);
        admin.setRoles(new HashSet<>(Set.of(role)));
        userRepository.save(admin);

        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .secure(true)
                .contentType(jsonType())
                .content(json(Map.of("email", admin.getEmail(), "password", TEST_PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        adminToken = objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("accessToken").asText();
    }

    @Test
    void hstsHeaderIsEmittedOnlyForSecureRequestsWhenEnabled() throws Exception {
        mockMvc.perform(get("/api/v1/users/me")
                .secure(true)
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(header().string("Strict-Transport-Security", "max-age=31536000 ; includeSubDomains"));

        mockMvc.perform(get("/api/v1/users/me")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(header().doesNotExist("Strict-Transport-Security"));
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
