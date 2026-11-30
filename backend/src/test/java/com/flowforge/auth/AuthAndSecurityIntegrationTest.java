package com.flowforge.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.security.JwtProperties;
import com.flowforge.security.JwtService;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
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

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthAndSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JwtProperties jwtProperties;

    @Test
    void registerSuccessNormalizesEmailHashesPasswordAndAssignsRequesterRole() throws Exception {
        Map<String, String> payload = Map.of(
            "fullName", "Ananya Jain",
            "email", "  Ananya.Test@Example.COM ",
            "password", "StrongPass123",
            "confirmPassword", "StrongPass123",
            "organizationName", "Apex Institute"
        );

        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(jsonMediaType())
                .content(toJson(payload)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
            .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.data.user.email").value("ananya.test@example.com"))
            .andExpect(jsonPath("$.data.user.roles[0]").value("REQUESTER"))
            .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist())
            .andReturn();

        User saved = userRepository.findByEmailWithDetails("ananya.test@example.com").orElseThrow();
        assertThat(saved.getPasswordHash()).isNotEqualTo("StrongPass123");
        assertThat(saved.getPasswordHash()).startsWith("$2");
        assertThat(passwordEncoder.matches("StrongPass123", saved.getPasswordHash())).isTrue();
        assertThat(saved.getRoles()).extracting(role -> role.getName()).containsExactly(RoleName.REQUESTER);

        String token = objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data").path("accessToken").asText();
        Claims claims = jwtService.parseAndValidate(token);
        assertThat(claims.getSubject()).isEqualTo("ananya.test@example.com");
        assertThat(claims.getId()).isNotBlank();
    }

    @Test
    void registerRejectsDuplicateEmailRegardlessOfCase() throws Exception {
        createUserWithRole("dup@example.com", "StrongPass123", RoleName.REQUESTER);

        Map<String, String> payload = Map.of(
            "fullName", "Duplicate User",
            "email", "DUP@EXAMPLE.COM",
            "password", "StrongPass123",
            "confirmPassword", "StrongPass123",
            "organizationName", "Other Org"
        );

        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(jsonMediaType())
                .content(toJson(payload)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.errorCode").value("CONFLICT"));
    }

    @Test
    void registerRejectsWeakPasswordAndPasswordMismatch() throws Exception {
        Map<String, String> weakPayload = Map.of(
            "fullName", "Weak User",
            "email", "weak@example.com",
            "password", "weak",
            "confirmPassword", "weak",
            "organizationName", "Weak Org"
        );

        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(jsonMediaType())
                .content(toJson(weakPayload)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.fieldErrors.password").exists());

        Map<String, String> mismatchPayload = Map.of(
            "fullName", "Mismatch User",
            "email", "mismatch@example.com",
            "password", "StrongPass123",
            "confirmPassword", "DifferentPass123",
            "organizationName", "Mismatch Org"
        );

        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(jsonMediaType())
                .content(toJson(mismatchPayload)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));
    }

    @Test
    void loginSuccessAndInvalidPasswordHandling() throws Exception {
        createUserWithRole("login@example.com", "StrongPass123", RoleName.REQUESTER);

        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                    "email", "LOGIN@example.com",
                    "password", "StrongPass123"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
            .andExpect(jsonPath("$.data.expiresInMs").isNumber())
            .andExpect(jsonPath("$.data.user.email").value("login@example.com"));

        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                    "email", "login@example.com",
                    "password", "WrongPass999"
                ))))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void jwtValidationRejectsTamperedAndExpiredTokens() throws Exception {
        createUserWithRole("jwt@example.com", "StrongPass123", RoleName.REQUESTER);
        String token = loginAndGetToken("jwt@example.com", "StrongPass123");

        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertThatThrownBy(() -> jwtService.parseAndValidate(tampered))
            .isInstanceOf(JwtException.class);

        SecretKey key = Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
        String expiredToken = Jwts.builder()
            .id(UUID.randomUUID().toString())
            .subject("jwt@example.com")
            .issuedAt(Date.from(Instant.now().minusSeconds(120)))
            .expiration(Date.from(Instant.now().minusSeconds(60)))
            .signWith(key, Jwts.SIG.HS256)
            .compact();

        mockMvc.perform(get("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpointRequiresValidTokenAndSupportsLogoutRevocation() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        createUserWithRole("session@example.com", "StrongPass123", RoleName.REQUESTER);
        String token = loginAndGetToken("session@example.com", "StrongPass123");

        mockMvc.perform(get("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.email").value("session@example.com"));

        mockMvc.perform(post("/api/v1/auth/logout")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void rbacEnforcesRoleAccessOnProtectedTestEndpoints() throws Exception {
        createUserWithRole("admin@example.com", "StrongPass123", RoleName.ADMIN);
        createUserWithRole("manager@example.com", "StrongPass123", RoleName.MANAGER);
        createUserWithRole("approver@example.com", "StrongPass123", RoleName.APPROVER);
        createUserWithRole("requester@example.com", "StrongPass123", RoleName.REQUESTER);

        String adminToken = loginAndGetToken("admin@example.com", "StrongPass123");
        String managerToken = loginAndGetToken("manager@example.com", "StrongPass123");
        String approverToken = loginAndGetToken("approver@example.com", "StrongPass123");
        String requesterToken = loginAndGetToken("requester@example.com", "StrongPass123");

        mockMvc.perform(get("/api/v1/admin/test").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.requiredRole").value("ADMIN"));

        mockMvc.perform(get("/api/v1/manager/test").header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.requiredRole").value("MANAGER"));

        mockMvc.perform(get("/api/v1/approver/test").header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.requiredRole").value("APPROVER"));

        mockMvc.perform(get("/api/v1/requester/test").header(HttpHeaders.AUTHORIZATION, "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.requiredRole").value("REQUESTER"));

        // Cross-role access must return 403 Forbidden
        mockMvc.perform(get("/api/v1/admin/test").header(HttpHeaders.AUTHORIZATION, "Bearer " + requesterToken))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        mockMvc.perform(get("/api/v1/manager/test").header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
            .andExpect(status().isForbidden());
    }

    @Test
    void profileApiUpdatesOnlyPermittedFieldsAndPreventsPrivilegeEscalation() throws Exception {
        createUserWithRole("profile@example.com", "StrongPass123", RoleName.REQUESTER);
        String token = loginAndGetToken("profile@example.com", "StrongPass123");

        String maliciousBody = """
            {
              "fullName": "Updated Profile Name",
              "roles": ["ADMIN"],
              "active": false,
              "email": "hacked@example.com"
            }
            """;

        mockMvc.perform(put("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(jsonMediaType())
                .content(maliciousBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.fullName").value("Updated Profile Name"))
            .andExpect(jsonPath("$.data.email").value("profile@example.com"))
            .andExpect(jsonPath("$.data.active").value(true))
            .andExpect(jsonPath("$.data.roles[0]").value("REQUESTER"));
    }

    private void createUserWithRole(String email, String rawPassword, RoleName roleName) {
        Organization org = new Organization();
        org.setName("Org " + roleName.name());
        org.setSlug("org-" + UUID.randomUUID().toString().substring(0, 8));
        org = organizationRepository.saveAndFlush(org);

        Role role = roleRepository.findByName(roleName).orElseThrow();

        User user = new User();
        user.setOrganization(org);
        user.setFullName("Test " + roleName.name());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setActive(true);
        user.getRoles().add(role);
        userRepository.saveAndFlush(user);
    }

    private String loginAndGetToken(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(jsonMediaType())
                .content(toJson(Map.of(
                    "email", email,
                    "password", password
                ))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("data").path("accessToken").asText();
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
