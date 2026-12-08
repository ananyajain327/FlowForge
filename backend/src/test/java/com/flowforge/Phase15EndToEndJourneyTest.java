package com.flowforge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.approval.dto.ApproveTaskRequest;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.notification.repository.NotificationOutboxEventRepository;
import com.flowforge.notification.service.NotificationOutboxStore;
import com.flowforge.notification.service.NotificationService;
import com.flowforge.sla.EscalationTargetType;
import com.flowforge.sla.SlaDurationUnit;
import com.flowforge.sla.dto.EscalationRuleDto;
import com.flowforge.sla.dto.SlaPolicyRequest;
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
import org.hamcrest.Matcher;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class Phase15EndToEndJourneyTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private NotificationOutboxEventRepository notificationOutboxRepository;
    @Autowired private NotificationOutboxStore notificationOutboxStore;
    @Autowired private NotificationService notificationService;

    @Test
    void completePlatformJourneyFromOrgSetupToAiCopilotShouldSucceed() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Organization org = new Organization();
        org.setName("E2E Corp " + suffix);
        org.setSlug("e2e-" + suffix);
        org.setStatus(OrganizationStatus.ACTIVE);
        org = organizationRepository.save(org);

        User admin = createUser(org, "E2E Admin", "e2e-admin-" + suffix + "@flowforge.test", RoleName.ADMIN);
        User approver = createUser(org, "E2E Approver", "e2e-app-" + suffix + "@flowforge.test", RoleName.APPROVER);
        User requester = createUser(org, "E2E Requester", "e2e-req-" + suffix + "@flowforge.test", RoleName.REQUESTER);

        String adminToken = login(admin.getEmail());
        String approverToken = login(approver.getEmail());
        String requesterToken = login(requester.getEmail());

        // 1. Admin creates Department
        MvcResult deptRes = mockMvc.perform(post("/api/v1/departments")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonType())
                .content(json(Map.of("name", "Operations " + suffix, "code", "OPS" + suffix))))
            .andExpect(status().isCreated())
            .andReturn();
        UUID deptId = UUID.fromString(readJson(deptRes).path("data").path("id").asText());

        // 2. Admin creates & publishes Workflow
        WorkflowRequest wfReq = new WorkflowRequest(
            "E2E Expense " + suffix,
            null,
            "End-to-end expense approval",
            "FINANCE",
            new SlaConfigDto(24, 6, true),
            new FormDefinitionDto(null, "Expense Form", "Enter details", List.of(
                new FormFieldDto(null, "amount", "Amount", FormFieldType.NUMBER, null, null, null, true, List.of(), null, 0)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "approve", "Approver Signoff", null, StepType.APPROVAL, 1,
                    AssigneeType.USER, RoleName.APPROVER, approver.getId(), null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 120),
                new WorkflowStepDto(null, "end", "Completed", null, StepType.END, 2, null, null, null, null, null, null, true, true, null, 0, 240)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approve", "Submit", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "approve", "end", "Approve", TransitionRouteType.NEXT, null, 1)
            )
        );
        MvcResult wfRes = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonType())
                .content(json(wfReq)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID wfId = UUID.fromString(readJson(wfRes).path("data").path("id").asText());

        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());

        // 3. Admin creates SLA policy
        SlaPolicyRequest slaReq = new SlaPolicyRequest(
            "E2E SLA " + suffix, "24h SLA", wfId, null, 24, SlaDurationUnit.HOURS,
            75, Map.of(), true, 1, true,
            List.of(new EscalationRuleDto(null, 1, 0, EscalationTargetType.SPECIFIC_USER, admin.getId(), null, false))
        );
        mockMvc.perform(post("/api/v1/sla/policies")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonType())
                .content(json(slaReq)))
            .andExpect(status().isCreated());

        // 4. Requester submits request
        MvcResult reqRes = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonType())
                .content(json(new CreateRequestDto(
                    wfId, deptId, "Team Laptop", "Need laptop for onboarding",
                    Map.of("amount", 1500), false, null
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("WAITING_FOR_APPROVAL"))
            .andReturn();
        String requestId = readJson(reqRes).path("data").path("id").asText();

        // 5. Approver checks Task Inbox & approves
        MvcResult inboxRes = mockMvc.perform(get("/api/v1/tasks/my-inbox")
                .header("Authorization", "Bearer " + approverToken))
            .andExpect(status().isOk())
            .andReturn();
        String taskId = readJson(inboxRes).path("data").path("items").get(0).path("id").asText();

        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/approve")
                .header("Authorization", "Bearer " + approverToken)
                .contentType(jsonType())
                .content(json(new ApproveTaskRequest("Approved for E2E", true))))
            .andExpect(status().isOk());

        // 6. Verify request completed
        mockMvc.perform(get("/api/v1/requests/" + requestId)
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        final java.util.UUID orgIdRef = org.getId();
        final java.util.Set<java.util.UUID> allowedRecipients = java.util.Set.of(admin.getId(), requester.getId(), approver.getId());
        notificationOutboxRepository.findAll().stream()
            .filter(e -> e.getStatus() == com.flowforge.notification.NotificationOutboxStatus.PENDING)
            .filter(e -> orgIdRef.equals(e.getOrganizationId()))
            .filter(e -> e.getRecipientUserId() != null && allowedRecipients.contains(e.getRecipientUserId()))
            .forEach(e -> {
                var payload = notificationOutboxStore.readPayload(e.getPayloadJson());
                notificationService.processNotificationEvent(com.flowforge.common.event.FlowForgeNotificationEvent.builder()
                    .organizationId(payload.organizationId())
                    .recipientUserId(payload.recipientUserId())
                    .recipientEmail(payload.recipientEmail())
                    .recipientName(payload.recipientName())
                    .type(payload.type())
                    .priority(payload.priority())
                    .title(payload.title())
                    .message(payload.message())
                    .relatedRequestId(payload.relatedRequestId())
                    .relatedTaskId(payload.relatedTaskId())
                    .relatedWorkflowId(payload.relatedWorkflowId())
                    .actionUrl(payload.actionUrl())
                    .dedupKey(payload.dedupKey())
                    .metadataSummary(payload.metadataSummary())
                    .emailTemplate(payload.emailTemplate())
                    .emailSubject(payload.emailSubject())
                    .critical(payload.critical())
                    .sendEmail(payload.sendEmail())
                    .build());
                e.setStatus(com.flowforge.notification.NotificationOutboxStatus.PROCESSED);
                notificationOutboxRepository.save(e);
            });

        // 7. Verify notifications & audit chain integrity
        mockMvc.perform(get("/api/v1/notifications")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content.length()", nnGte(1)));

        mockMvc.perform(get("/api/v1/audit-logs/verify-integrity")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.valid").value(true));

        // 8. Verify Analytics overview reflects completed request
        mockMvc.perform(get("/api/v1/analytics/overview")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.kpis.length()", nnGte(10)));

        // 9. Verify AI Copilot workflow draft generation
        mockMvc.perform(post("/api/v1/ai/workflows/generate")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonType())
                .content(json(Map.of("prompt", "Create a student leave approval workflow with mentor and HOD approval."))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.validation.valid").value(true));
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
