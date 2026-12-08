package com.flowforge.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class Phase16RecommendationsIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void returnsExplainableUserControlledRecommendations() throws Exception {
        mockMvc.perform(get("/api/v1/analytics/recommendations"))
            .andExpect(status().isUnauthorized());

        Organization org = new Organization();
        org.setName("Rec Org " + UUID.randomUUID());
        org.setSlug("rec-" + UUID.randomUUID().toString().substring(0, 8));
        org.setStatus(OrganizationStatus.ACTIVE);
        org = organizationRepository.save(org);

        Role adminRole = roleRepository.findByName(RoleName.ADMIN).orElseThrow();
        String email = "rec-" + UUID.randomUUID().toString().substring(0, 6) + "@example.com";
        User admin = new User();
        admin.setOrganization(org);
        admin.setFullName("Rec Admin");
        admin.setEmail(email);
        admin.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        admin.setActive(true);
        admin.setRoles(new HashSet<>(Set.of(adminRole)));
        userRepository.save(admin);

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", TEST_PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
            .path("data").path("accessToken").asText();

        mockMvc.perform(get("/api/v1/analytics/recommendations")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()", greaterThanOrEqualTo(1)))
            .andExpect(jsonPath("$.data[0].userControlled").value(true))
            .andExpect(jsonPath("$.data[0].explanation").isNotEmpty())
            .andExpect(jsonPath("$.data[0].suggestedAction").isNotEmpty());
    }
}
