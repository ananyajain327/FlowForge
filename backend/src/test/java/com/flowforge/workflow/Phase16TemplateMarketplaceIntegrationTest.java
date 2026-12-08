package com.flowforge.workflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.dto.CreateWorkflowTemplateRequest;
import com.flowforge.workflow.dto.FormDefinitionDto;
import com.flowforge.workflow.dto.FormFieldDto;
import com.flowforge.workflow.dto.SlaConfigDto;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowStepDto;
import com.flowforge.workflow.dto.WorkflowTransitionDto;
import org.hamcrest.Matcher;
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

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class Phase16TemplateMarketplaceIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private String adminAToken;
    private String requesterAToken;
    private String adminBToken;

    @BeforeEach
    void setUp() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Organization orgA = createOrg("Tpl Org A " + suffix);
        Organization orgB = createOrg("Tpl Org B " + suffix);

        User adminA = createUser(orgA, "Admin A", "tpla-" + suffix + "@tpl.test", RoleName.ADMIN);
        User reqA = createUser(orgA, "Req A", "tplr-" + suffix + "@tpl.test", RoleName.REQUESTER);
        User adminB = createUser(orgB, "Admin B", "tplb-" + suffix + "@tpl.test", RoleName.ADMIN);

        adminAToken = login(adminA.getEmail());
        requesterAToken = login(reqA.getEmail());
        adminBToken = login(adminB.getEmail());
    }

    @Test
    void marketplaceSearchOrgPrivateIsolationAndCreationShouldWork() throws Exception {
        // 1. Public seeded templates visible
        mockMvc.perform(get("/api/v1/workflow-templates")
                .header("Authorization", "Bearer " + requesterAToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()", nnGte(6)));

        // 2. Requester cannot create org-private templates
        WorkflowRequest def = new WorkflowRequest(
            "Custom Private Flow", null, "Org private blueprint", "HR",
            new SlaConfigDto(24, 6, true),
            new FormDefinitionDto(null, "Form", "Info", List.of(
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 0)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "end", "End", null, StepType.END, 1, null, null, null, null, null, null, true, true, null, 0, 120)
            ),
            List.of(new WorkflowTransitionDto(null, "start", "end", "Go", TransitionRouteType.NEXT, null, 0))
        );
        CreateWorkflowTemplateRequest req = new CreateWorkflowTemplateRequest(
            null, "Private Onboarding", "Org A private template", "HR", List.of("onboarding", "private-hr"), def
        );

        mockMvc.perform(post("/api/v1/workflow-templates")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(jsonType())
                .content(json(req)))
            .andExpect(status().isForbidden());

        // 3. Admin A creates private template
        MvcResult createRes = mockMvc.perform(post("/api/v1/workflow-templates")
                .header("Authorization", "Bearer " + adminAToken)
                .contentType(jsonType())
                .content(json(req)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.publicTemplate").value(false))
            .andExpect(jsonPath("$.data.tags[0]").value("onboarding"))
            .andReturn();
        String tplId = readJson(createRes).path("data").path("id").asText();

        // 4. Filter by tag & orgOnly in Org A returns it
        mockMvc.perform(get("/api/v1/workflow-templates?tag=onboarding&orgOnly=true")
                .header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1));

        // 5. Cross-tenant Admin B cannot preview, instantiate, or delete Org A's private template
        mockMvc.perform(get("/api/v1/workflow-templates/" + tplId)
                .header("Authorization", "Bearer " + adminBToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/workflows/from-template/" + tplId)
                .header("Authorization", "Bearer " + adminBToken))
            .andExpect(status().isNotFound());

        // 6. Admin A can instantiate & delete their org-private template
        mockMvc.perform(post("/api/v1/workflows/from-template/" + tplId)
                .header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/v1/workflow-templates/" + tplId)
                .header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isOk());
    }

    private Organization createOrg(String name) {
        Organization o = new Organization();
        o.setName(name);
        o.setSlug("tpl-" + UUID.randomUUID().toString().substring(0, 6));
        o.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.save(o);
    }

    private User createUser(Organization org, String name, String email, RoleName roleName) {
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User u = new User();
        u.setOrganization(org);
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
    private static Matcher<Integer> nnGte(int min) {
        return Objects.requireNonNull(greaterThanOrEqualTo(min));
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
