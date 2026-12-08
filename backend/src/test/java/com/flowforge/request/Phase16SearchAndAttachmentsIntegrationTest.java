package com.flowforge.request;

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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "flowforge.storage.upload-dir=target/test-uploads")
@Transactional
class Phase16SearchAndAttachmentsIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void supportsAdvancedSearchAndSecureDocumentAttachments() throws Exception {
        Organization orgA = saveOrg("Attach Org A");
        Organization orgB = saveOrg("Attach Org B");

        Department deptEng = saveDept(orgA, "Engineering", "ENG");
        User adminA = saveUser(orgA, "Admin A", "admin-att-a-" + shortId() + "@example.com", RoleName.ADMIN);
        User reqA1 = saveUser(orgA, "Requester One", "req-att-1-" + shortId() + "@example.com", RoleName.REQUESTER);
        User reqA2 = saveUser(orgA, "Requester Two", "req-att-2-" + shortId() + "@example.com", RoleName.REQUESTER);
        User adminB = saveUser(orgB, "Admin B", "admin-att-b-" + shortId() + "@example.com", RoleName.ADMIN);

        String adminAToken = login(adminA.getEmail());
        String reqA1Token = login(reqA1.getEmail());
        String reqA2Token = login(reqA2.getEmail());
        String adminBToken = login(adminB.getEmail());

        String workflowId = createAndPublishWorkflow(adminAToken);

        // Create request as reqA1
        MvcResult createReqRes = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + reqA1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "workflowId", workflowId,
                    "departmentId", deptEng.getId(),
                    "title", "Laptop Procurement Quote",
                    "description", "Needs PDF vendor quote",
                    "saveAsDraft", false,
                    "formData", Map.of("reason", "New laptop")
                ))))
            .andExpect(status().isCreated())
            .andReturn();
        String requestId = readJson(createReqRes).path("data").path("id").asText();

        // Search by title, department, status
        mockMvc.perform(get("/api/v1/requests")
                .header("Authorization", "Bearer " + adminAToken)
                .param("search", "Procurement")
                .param("departmentId", deptEng.getId().toString())
                .param("status", "WAITING_FOR_APPROVAL"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].id").value(requestId));

        // Reject dangerous executable/HTML upload
        MockMultipartFile badFile = new MockMultipartFile(
            "file", "malware.html", "text/html", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/v1/requests/{id}/attachments", requestId)
                .file(badFile)
                .header("Authorization", "Bearer " + reqA1Token))
            .andExpect(status().isBadRequest());

        // Upload valid PDF
        byte[] pdfBytes = "%PDF-1.4\n%Valid test document".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile validPdf = new MockMultipartFile(
            "file", "vendor-quote.pdf", "application/pdf", pdfBytes
        );
        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/requests/{id}/attachments", requestId)
                .file(validPdf)
                .header("Authorization", "Bearer " + reqA1Token))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.originalFilename").value("vendor-quote.pdf"))
            .andExpect(jsonPath("$.data.contentType").value("application/pdf"))
            .andReturn();
        String attachmentId = readJson(uploadRes).path("data").path("id").asText();

        // Another requester in the same org cannot view or download
        mockMvc.perform(get("/api/v1/requests/{id}/attachments", requestId)
                .header("Authorization", "Bearer " + reqA2Token))
            .andExpect(status().isForbidden());

        // Cross-org admin gets 404
        mockMvc.perform(get("/api/v1/requests/{id}/attachments/{attId}/download", requestId, attachmentId)
                .header("Authorization", "Bearer " + adminBToken))
            .andExpect(status().isNotFound());

        // Authorized admin downloads securely with nosniff + attachment disposition
        MvcResult dlRes = mockMvc.perform(get("/api/v1/requests/{id}/attachments/{attId}/download", requestId, attachmentId)
                .header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")))
            .andReturn();
        assertThat(dlRes.getResponse().getContentAsByteArray()).isEqualTo(pdfBytes);

        // Uploader can delete
        mockMvc.perform(delete("/api/v1/requests/{id}/attachments/{attId}", requestId, attachmentId)
                .header("Authorization", "Bearer " + reqA1Token))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/requests/{id}/attachments", requestId)
                .header("Authorization", "Bearer " + reqA1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(0));
    }

    private Organization saveOrg(String name) {
        Organization o = new Organization();
        o.setName(name + " " + shortId());
        o.setSlug("org-" + shortId());
        o.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.save(o);
    }

    private Department saveDept(Organization org, String name, String code) {
        Department d = new Department();
        d.setOrganization(org);
        d.setName(name);
        d.setCode(code + "-" + shortId());
        d.setStatus(DepartmentStatus.ACTIVE);
        return departmentRepository.save(d);
    }

    private User saveUser(Organization org, String fullName, String email, RoleName roleName) {
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User u = new User();
        u.setOrganization(org);
        u.setFullName(fullName);
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        u.setActive(true);
        u.setRoles(new HashSet<>(Set.of(role)));
        return userRepository.save(u);
    }

    private String login(String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", TEST_PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        return readJson(res).path("data").path("accessToken").asText();
    }

    private String createAndPublishWorkflow(String adminToken) throws Exception {
        WorkflowRequest req = new WorkflowRequest(
            "Procurement Flow",
            "WF_PROC_" + shortId().toUpperCase(),
            "Procurement approval workflow",
            "PROCUREMENT",
            new SlaConfigDto(24, 18, true),
            new FormDefinitionDto(null, "Procurement Form", "Details", List.of(
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 0)
            )),
            List.of(
                new WorkflowStepDto(null, "START", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "REVIEW", "Manager Review", null, StepType.APPROVAL, 1, AssigneeType.ROLE, RoleName.ADMIN, null, null, ApprovalPolicy.ANY_ONE, null, true, true, null, 0, 120),
                new WorkflowStepDto(null, "END", "Completed", null, StepType.END, 2, null, null, null, null, null, null, true, true, null, 0, 240)
            ),
            List.of(
                new WorkflowTransitionDto(null, "START", "REVIEW", "Submit", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "REVIEW", "END", "Approve", TransitionRouteType.NEXT, null, 1)
            )
        );
        MvcResult createRes = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn();
        String wfId = readJson(createRes).path("data").path("id").asText();
        mockMvc.perform(post("/api/v1/workflows/{id}/publish", wfId)
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
        return wfId;
    }

    private JsonNode readJson(MvcResult res) throws Exception {
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private String shortId() {
        return UUID.randomUUID().toString().substring(0, 6);
    }
}
