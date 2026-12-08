package com.flowforge.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.auth.dto.RegisterRequest;
import com.flowforge.common.exception.ForbiddenActionException;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.user.RoleName;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "flowforge.bootstrap.enabled=false",
    "flowforge.bootstrap.secret="
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RegistrationBootstrapSecurityIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private AuthenticationService authenticationService;

    @BeforeEach
    void setup() throws Exception {
        userRepository.findAll().forEach(u -> {
            if (u.getRoles().removeIf(r -> r.getName() == RoleName.ADMIN)) {
                userRepository.saveAndFlush(u);
            }
        });
        ReflectionTestUtils.setField(authenticationService, "bootstrapEnabled", false);
        ReflectionTestUtils.setField(authenticationService, "bootstrapSecret", "");
    }

    @AfterEach
    void resetBootstrapFlags() throws Exception {
        ReflectionTestUtils.setField(authenticationService, "bootstrapEnabled", false);
        ReflectionTestUtils.setField(authenticationService, "bootstrapSecret", "");
    }

    @Test
    void registrationCreatesWorkspaceOwnerAdminAndSeparateTenant() throws Exception {
        String email1 = "owner1-" + shortId() + "@example.com";
        String email2 = "owner2-" + shortId() + "@example.com";

        String token1 = register(email1, "Same Name Org");
        String token2 = register(email2, "Same Name Org");

        User u1 = userRepository.findByEmailWithDetails(email1).orElseThrow();
        User u2 = userRepository.findByEmailWithDetails(email2).orElseThrow();

        assertThat(u1.getRoles()).extracting(r -> r.getName()).containsExactly(RoleName.ADMIN);
        assertThat(u2.getRoles()).extracting(r -> r.getName()).containsExactly(RoleName.ADMIN);
        assertThat(u1.getOrganization().getId()).isNotEqualTo(u2.getOrganization().getId());
        assertThat(u1.getOrganization().getName()).isEqualTo("Same Name Org");
        assertThat(u2.getOrganization().getName()).isEqualTo("Same Name Org");

        mockMvc.perform(get("/api/v1/organizations/me/dashboard")
                .header("Authorization", "Bearer " + token1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalUsers").value(1));

        mockMvc.perform(get("/api/v1/organizations/me/dashboard")
                .header("Authorization", "Bearer " + token2))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalUsers").value(1));
    }

    @Test
    void registrationIgnoresClientSuppliedRoleAndOrgId() throws Exception {
        String email = "inject-" + shortId() + "@example.com";
        String body = "{" +
            "\"fullName\":\"Injected User\"," +
            "\"email\":\"" + email + "\"," +
            "\"password\":\"StrongPass123\"," +
            "\"confirmPassword\":\"StrongPass123\"," +
            "\"organizationName\":\"Injected Org\"," +
            "\"roles\":[\"REQUESTER\"]," +
            "\"organizationId\":\"" + UUID.randomUUID() + "\"," +
            "\"admin\":false" +
            "}";

        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.user.roles[0]").value("ADMIN"));

        User saved = userRepository.findByEmailWithDetails(email).orElseThrow();
        assertThat(saved.getRoles()).extracting(r -> r.getName()).containsExactly(RoleName.ADMIN);
    }

    @Test
    void bootstrapDisabledByDefault() throws Exception {
        mockMvc.perform(post("/api/v1/auth/bootstrap-admin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "fullName", "Boot Admin",
                    "email", "boot-" + shortId() + "@example.com",
                    "password", "StrongPass123",
                    "confirmPassword", "StrongPass123",
                    "organizationName", "Boot Org"
                ))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
    }

    @Test
    void controlledBootstrapRequiresSecretAndRejectsRepeat() throws Exception {
        ReflectionTestUtils.setField(authenticationService, "bootstrapEnabled", true);
        ReflectionTestUtils.setField(authenticationService, "bootstrapSecret", "top-secret");

        mockMvc.perform(post("/api/v1/auth/bootstrap-admin")
                .header("X-Bootstrap-Secret", "wrong")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(regBody("wrong-" + shortId() + "@example.com"))))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/auth/bootstrap-admin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(regBody("missing-" + shortId() + "@example.com"))))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/auth/bootstrap-admin")
                .header("X-Bootstrap-Secret", "top-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(regBody("first-" + shortId() + "@example.com"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.user.roles[0]").value("ADMIN"));

        mockMvc.perform(post("/api/v1/auth/bootstrap-admin")
                .header("X-Bootstrap-Secret", "top-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(regBody("second-" + shortId() + "@example.com"))))
            .andExpect(status().isForbidden());
    }

    private String register(String email, String orgName) throws Exception {
        String result = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "fullName", "Owner " + email,
                    "email", email,
                    "password", "StrongPass123",
                    "confirmPassword", "StrongPass123",
                    "organizationName", orgName
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.user.roles[0]").value("ADMIN"))
            .andReturn().getResponse().getContentAsString();
        JsonNode root = objectMapper.readTree(result);
        return root.path("data").path("accessToken").asText();
    }

    private Map<String, String> regBody(String email) {
        return Map.of(
            "fullName", "Boot Admin",
            "email", email,
            "password", "StrongPass123",
            "confirmPassword", "StrongPass123",
            "organizationName", "Boot Org " + shortId()
        );
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

}