package com.flowforge.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.approval.dto.ApproveTaskRequest;
import com.flowforge.approval.dto.RejectTaskRequest;
import com.flowforge.audit.AuditOutcome;
import com.flowforge.audit.entity.AuditLog;
import com.flowforge.audit.repository.AuditLogRepository;
import com.flowforge.audit.service.AuditService;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.common.util.NullSafe;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.notification.dto.UpdateNotificationPreferenceRequest;
import com.flowforge.notification.email.EmailDeliveryService;
import com.flowforge.notification.email.MailProperties;
import com.flowforge.notification.entity.EmailDeliveryJob;
import com.flowforge.notification.repository.EmailDeliveryJobRepository;
import com.flowforge.notification.repository.NotificationOutboxEventRepository;
import com.flowforge.notification.repository.NotificationRepository;
import com.flowforge.notification.service.NotificationOutboxStore;
import com.flowforge.notification.service.NotificationService;
import com.flowforge.notification.service.NotificationService;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.sla.dto.EscalationRuleDto;
import com.flowforge.sla.dto.SlaPolicyRequest;
import com.flowforge.sla.entity.SlaTrackingRecord;
import com.flowforge.sla.repository.SlaTrackingRecordRepository;
import com.flowforge.sla.service.SlaMonitoringService;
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
import jakarta.mail.internet.MimeMessage;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.test.context.TestPropertySource(properties = "flowforge.mail.scheduler-enabled=false")
@Transactional
class Phase10NotificationAndAuditIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationService notificationService;
    @Autowired private NotificationOutboxEventRepository notificationOutboxRepository;
    @Autowired private NotificationOutboxStore notificationOutboxStore;
    @Autowired private EmailDeliveryJobRepository emailJobRepository;
    @Autowired private EmailDeliveryService emailDeliveryService;
    @Autowired private MailProperties mailProperties;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private AuditService auditService;
    @Autowired private SlaTrackingRecordRepository slaRecordRepository;
    @Autowired private SlaMonitoringService slaMonitoringService;

    @MockBean
    private JavaMailSender javaMailSender;

    private Organization org;
    private Organization otherOrg;
    private Department dept;
    private User admin;
    private User requester;
    private User approver;
    private User manager;
    private User otherOrgAdmin;

    private String adminToken;
    private String requesterToken;
    private String approverToken;
    private String otherOrgAdminToken;

    @BeforeEach
    void setUp() throws Exception {
        mailProperties.setEnabled(false);

        org = new Organization();
        org.setName("Phase10 Org");
        org.setSlug("phase10-org-" + UUID.randomUUID().toString().substring(0, 6));
        org.setStatus(OrganizationStatus.ACTIVE);
        org = organizationRepository.save(org);

        otherOrg = new Organization();
        otherOrg.setName("Phase10 Other Org");
        otherOrg.setSlug("phase10-other-" + UUID.randomUUID().toString().substring(0, 6));
        otherOrg.setStatus(OrganizationStatus.ACTIVE);
        otherOrg = organizationRepository.save(otherOrg);

        dept = new Department();
        dept.setOrganization(org);
        dept.setName("Operations");
        dept.setCode("OPS");
        dept.setStatus(DepartmentStatus.ACTIVE);
        dept = departmentRepository.save(dept);

        admin = createUser(org, dept, "Admin User", "p10admin@flowforge.test", RoleName.ADMIN);
        requester = createUser(org, dept, "Requester User", "p10req@flowforge.test", RoleName.REQUESTER);
        approver = createUser(org, dept, "Approver User", "p10app@flowforge.test", RoleName.APPROVER);
        manager = createUser(org, dept, "Manager User", "p10mgr@flowforge.test", RoleName.MANAGER);
        otherOrgAdmin = createUser(otherOrg, null, "Other Admin", "p10other@flowforge.test", RoleName.ADMIN);

        adminToken = login(admin.getEmail());
        requesterToken = login(requester.getEmail());
        approverToken = login(approver.getEmail());
        otherOrgAdminToken = login(otherOrgAdmin.getEmail());
    }

    @Test
    void endToEndRequestApprovalSlaAndAuditFlow() throws Exception {
        UUID workflowId = createAndPublishApprovalWorkflow();

        // Configure SLA policy with escalation to manager
        SlaPolicyRequest slaReq = new SlaPolicyRequest(
            "Approval SLA", "1h SLA", workflowId, null, 1, com.flowforge.sla.SlaDurationUnit.HOURS,
            75, Map.of(), true, 1, true,
            List.of(new EscalationRuleDto(null, 1, 0, com.flowforge.sla.EscalationTargetType.SPECIFIC_USER, manager.getId(), null, false))
        );
        mockMvc.perform(post("/api/v1/sla/policies")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(slaReq)))
            .andExpect(status().isCreated());

        // 1. Requester submits request -> Requester notified + Approver notified + Audit recorded
        CreateRequestDto reqDto = new CreateRequestDto(
            workflowId, dept.getId(), "Laptop Procurement", "Need dev laptop",
            Map.of("amount", 1200), false, null
        );
        MvcResult submitRes = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(reqDto)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID requestId = extractId(submitRes);

        drainNotificationOutbox();
        // Approver receives TASK_ASSIGNED notification & unread count >= 1
        mockMvc.perform(get("/api/v1/notifications/unread-count")
                .header("Authorization", "Bearer " + approverToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.unreadCount").value(nnGte(1)));

        // Fetch taskId from approver's inbox
        MvcResult inboxRes = mockMvc.perform(get("/api/v1/tasks/my-inbox")
                .header("Authorization", "Bearer " + approverToken))
            .andExpect(status().isOk())
            .andReturn();
        UUID taskId = UUID.fromString(objectMapper.readTree(inboxRes.getResponse().getContentAsString())
            .path("data").path("items").get(0).path("id").asText());

        // Simulate SLA breach & escalation before approval
        SlaTrackingRecord slaRec = slaRecordRepository.findByTaskId(taskId).orElseThrow();
        slaRec.setWarningAt(Instant.now().minus(2, ChronoUnit.HOURS));
        slaRec.setDueAt(Instant.now().minus(1, ChronoUnit.HOURS));
        slaRecordRepository.saveAndFlush(slaRec);

        slaMonitoringService.runMonitoringCycle();

        drainNotificationOutbox();
        // Manager received ESCALATION notification
        mockMvc.perform(get("/api/v1/notifications")
                .param("type", "ESCALATION")
                .header("Authorization", "Bearer " + login(manager.getEmail())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(nnGte(1)));

        // Approver approves task -> Requester receives REQUEST_APPROVED
        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/approve")
                .header("Authorization", "Bearer " + approverToken)
                .contentType(jsonMediaType())
                .content(toJson(new ApproveTaskRequest("Approved for engineering", false))))
            .andExpect(status().isOk());

        drainNotificationOutbox();
        mockMvc.perform(get("/api/v1/notifications")
                .param("type", "REQUEST_APPROVED")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(nnGte(1)));

        drainNotificationOutbox();
        // Verify email delivery jobs were queued cleanly via EmailTemplateService
        assertTrue(emailJobRepository.count() >= 1);

        // Admin verifies Audit Trail + Integrity Hash Chain
        mockMvc.perform(get("/api/v1/audit-logs")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(nnGte(5)));

        mockMvc.perform(get("/api/v1/audit-logs/statistics")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalEvents").value(nnGte(5)));

        mockMvc.perform(get("/api/v1/audit-logs/verify-integrity")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.valid").value(true));

        // Check requestId is referenced in audit logs
        List<AuditLog> logs = auditLogRepository.findByOrganizationIdOrderBySequenceNumberAsc(org.getId());
        assertTrue(logs.stream().anyMatch(l -> "REQUEST_SUBMITTED".equals(l.getAction()) && requestId.toString().equals(l.getEntityId())));
        assertTrue(logs.stream().anyMatch(l -> "APPROVAL_APPROVED".equals(l.getAction())));
        assertTrue(logs.stream().anyMatch(l -> "SLA_BREACHED".equals(l.getAction())));
        assertTrue(logs.stream().anyMatch(l -> "ESCALATION_TRIGGERED".equals(l.getAction())));
    }

    @Test
    void notificationLifecyclePreferencesDedupAndTenantIsolation() throws Exception {
        // Disable task assignment notifications for approver
        mockMvc.perform(put("/api/v1/notification-preferences")
                .header("Authorization", "Bearer " + approverToken)
                .contentType(jsonMediaType())
                .content(toJson(new UpdateNotificationPreferenceRequest(
                    true, true, false, true, true, true, true, true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.taskAssignmentEnabled").value(false));

        // Suppressed TASK_ASSIGNED should not be created
        notificationService.processNotificationEvent(FlowForgeNotificationEvent.builder()
            .organizationId(org.getId())
            .recipientUserId(approver.getId())
            .type(NotificationType.TASK_ASSIGNED)
            .priority(NotificationPriority.NORMAL)
            .title("Suppressed task")
            .message("Should be filtered by preference")
            .build());
        assertEquals(0, notificationRepository.countByOrganizationIdAndRecipientUserIdAndReadFalse(org.getId(), approver.getId()));

        // Critical SYSTEM_ALERT must NOT be suppressed even if preferences are disabled
        notificationService.processNotificationEvent(FlowForgeNotificationEvent.builder()
            .organizationId(org.getId())
            .recipientUserId(approver.getId())
            .type(NotificationType.SYSTEM_ALERT)
            .priority(NotificationPriority.CRITICAL)
            .title("Critical Alert")
            .message("Security notice")
            .dedupKey("crit-1")
            .critical(true)
            .build());

        // Duplicate dedupKey must be ignored
        notificationService.processNotificationEvent(FlowForgeNotificationEvent.builder()
            .organizationId(org.getId())
            .recipientUserId(approver.getId())
            .type(NotificationType.SYSTEM_ALERT)
            .priority(NotificationPriority.CRITICAL)
            .title("Critical Alert Duplicate")
            .message("Duplicate should not be stored")
            .dedupKey("crit-1")
            .critical(true)
            .build());

        assertEquals(1, notificationRepository.countByOrganizationIdAndRecipientUserIdAndReadFalse(org.getId(), approver.getId()));

        UUID notifId = notificationRepository.findAll().stream()
            .filter(n -> n.getRecipientUserId().equals(approver.getId()))
            .findFirst().orElseThrow().getId();

        // Another user (requester) cannot read or mark approver's notification
        mockMvc.perform(patch("/api/v1/notifications/" + notifId + "/read")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isNotFound());

        // Approver marks read, then unread, then mark-all-read, then deletes
        mockMvc.perform(patch("/api/v1/notifications/" + notifId + "/read")
                .header("Authorization", "Bearer " + approverToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.read").value(true));

        mockMvc.perform(patch("/api/v1/notifications/" + notifId + "/unread")
                .header("Authorization", "Bearer " + approverToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.read").value(false));

        mockMvc.perform(patch("/api/v1/notifications/read-all")
                .header("Authorization", "Bearer " + approverToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.updated").value(1));

        mockMvc.perform(delete("/api/v1/notifications/" + notifId)
                .header("Authorization", "Bearer " + approverToken))
            .andExpect(status().isOk());
    }

    @Test
    void emailDeliveryModesRetryAndDuplicatePrevention() throws Exception {
        // Isolate from leftover PENDING/RETRYING jobs committed by other test classes in the shared H2 DB.
        emailJobRepository.deleteAll();
        emailJobRepository.flush();

        mailProperties.setMaxRetries(2);
        mailProperties.setRetryDelaySeconds(0);

        // Enqueue email with dedupKey; duplicate dedupKey is ignored
        EmailDeliveryJob job1 = emailDeliveryService.enqueueEmail(
            org.getId(), requester.getId(), requester.getEmail(),
            "TASK_ASSIGNED", "Task Subject", "<p>Hi</p>", "Hi", "email-dedup-1");
        assertNotNull(job1);
        EmailDeliveryJob dup = emailDeliveryService.enqueueEmail(
            org.getId(), requester.getId(), requester.getEmail(),
            "TASK_ASSIGNED", "Task Subject", "<p>Hi</p>", "Hi", "email-dedup-1");
        assertEquals(null, dup);
        emailJobRepository.flush();

        // Disabled mode leaves job PENDING (never falsely marks SENT)
        mailProperties.setEnabled(false);
        assertEquals(0, emailDeliveryService.processPendingJobs());
        assertEquals(EmailDeliveryStatus.PENDING,
            emailJobRepository.findById(NullSafe.uuid(job1.getId())).orElseThrow().getStatus());

        // Enabled mode with failing SMTP -> RETRYING then FAILED after maxRetries
        MimeMessage mime = Objects.requireNonNull(mock(MimeMessage.class));
        when(javaMailSender.createMimeMessage()).thenReturn(mime);
        doThrow(new MailSendException("SMTP unreachable")).when(javaMailSender).send(mime);

        mailProperties.setEnabled(true);
        mailProperties.setMaxRetries(2);
        mailProperties.setRetryDelaySeconds(0);

        assertEquals(1, emailDeliveryService.processPendingJobs());
        EmailDeliveryJob afterFirstFail = emailJobRepository.findById(NullSafe.uuid(job1.getId())).orElseThrow();
        assertEquals(EmailDeliveryStatus.RETRYING, afterFirstFail.getStatus());
        assertEquals(1, afterFirstFail.getRetryCount());

        assertEquals(1, emailDeliveryService.processPendingJobs());
        EmailDeliveryJob afterSecondFail = emailJobRepository.findById(NullSafe.uuid(job1.getId())).orElseThrow();
        assertEquals(EmailDeliveryStatus.FAILED, afterSecondFail.getStatus());
        assertEquals(2, afterSecondFail.getRetryCount());

        // Ordinary user cannot access email-delivery admin API
        mockMvc.perform(get("/api/v1/email-delivery/status")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isForbidden());

        // Admin retries failed job when SMTP recovers -> SENT
        doNothing().when(javaMailSender).send(mime);
        mockMvc.perform(post("/api/v1/email-delivery/" + job1.getId() + "/retry")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("SENT"));
    }

    @Test
    void zeroDelayRetryRemainsImmediatelyDueWithoutTimestampRoundingDrift() {
        emailJobRepository.deleteAll();
        emailJobRepository.flush();

        mailProperties.setEnabled(true);
        mailProperties.setMaxRetries(5);
        mailProperties.setRetryDelaySeconds(0);

        EmailDeliveryJob job = emailDeliveryService.enqueueEmail(
            org.getId(), requester.getId(), requester.getEmail(),
            "TASK_ASSIGNED", "Zero Delay Retry", "<p>Hi</p>", "Hi", "email-zero-delay-1"
        );
        assertNotNull(job);
        emailJobRepository.flush();

        MimeMessage mime = Objects.requireNonNull(mock(MimeMessage.class));
        when(javaMailSender.createMimeMessage()).thenReturn(mime);
        doThrow(new MailSendException("SMTP transient")).when(javaMailSender).send(mime);

        for (int attempt = 1; attempt <= 4; attempt++) {
            assertEquals(1, emailDeliveryService.processPendingJobs());
            EmailDeliveryJob updated = emailJobRepository.findById(NullSafe.uuid(job.getId())).orElseThrow();
            assertEquals(EmailDeliveryStatus.RETRYING, updated.getStatus());
            assertEquals(attempt, updated.getRetryCount());
            assertNotNull(updated.getNextRetryAt());
            assertEquals(0, updated.getNextRetryAt().getNano());
        }

        assertEquals(1, emailDeliveryService.processPendingJobs());
        EmailDeliveryJob failed = emailJobRepository.findById(NullSafe.uuid(job.getId())).orElseThrow();
        assertEquals(EmailDeliveryStatus.FAILED, failed.getStatus());
        assertEquals(5, failed.getRetryCount());
    }

    @Test
    void auditSecurityCsvInjectionProtectionAndTenantIsolation() throws Exception {
        // Non-admin cannot access audit logs
        mockMvc.perform(get("/api/v1/audit-logs")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isForbidden());

        // Record an audit event with formula-injection payload and a secret-like field
        auditService.record(FlowForgeAuditEvent.builder()
            .organizationId(org.getId())
            .actorUserId(admin.getId())
            .actorName("=CMD('calc')")
            .actorRole("[ADMIN]")
            .action("CUSTOM_CHECK")
            .entityType("REQUEST")
            .entityId("req-csv-1")
            .entityDisplay("+HYPERLINK(\"http://evil\")")
            .outcome(AuditOutcome.SUCCESS)
            .reason("password=SuperSecretPassword123")
            .build());

        // Verify password was redacted before persistence
        AuditLog stored = auditLogRepository.findByOrganizationIdOrderBySequenceNumberAsc(org.getId()).stream()
            .filter(l -> "CUSTOM_CHECK".equals(l.getAction()))
            .findFirst().orElseThrow();
        assertFalse(stored.getReason().contains("SuperSecretPassword123"));
        assertTrue(stored.getReason().contains("[REDACTED]"));

        // Export CSV and verify formula neutralization
        MvcResult csvRes = mockMvc.perform(get("/api/v1/audit-logs/export")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("text/csv"))
            .andReturn();
        String csvBody = csvRes.getResponse().getContentAsString();
        assertTrue(csvBody.contains("'=CMD('calc')"));
        assertTrue(csvBody.contains("'+HYPERLINK"));
        assertFalse(csvBody.contains("SuperSecretPassword123"));

        // Tenant isolation: otherOrgAdmin sees zero records from org
        MvcResult otherCsv = mockMvc.perform(get("/api/v1/audit-logs")
                .param("action", "CUSTOM_CHECK")
                .header("Authorization", "Bearer " + otherOrgAdminToken))
            .andExpect(status().isOk())
            .andReturn();
        assertEquals(0, objectMapper.readTree(otherCsv.getResponse().getContentAsString())
            .path("data").path("totalElements").asInt());

        // Append-only: PUT/DELETE on /api/v1/audit-logs/{id} are not exposed
        mockMvc.perform(delete("/api/v1/audit-logs/" + stored.getId())
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().is4xxClientError());
    }

    @Test
    void auditHashChainRemainsVerifiableWithSecondPrecisionTimestamps() {
        // MySQL persists audit_logs.created_at as TIMESTAMP (second precision). The hash is
        // computed over created_at, so the value that is hashed must already be second-precision;
        // otherwise verify-integrity reports a false tamper after a DB round-trip.
        auditService.record(FlowForgeAuditEvent.builder()
            .organizationId(org.getId())
            .actorUserId(admin.getId())
            .actorName("Precision Admin")
            .actorRole("[ADMIN]")
            .action("PRECISION_CHECK_1")
            .entityType("SYSTEM")
            .outcome(AuditOutcome.SUCCESS)
            .build());
        auditService.record(FlowForgeAuditEvent.builder()
            .organizationId(org.getId())
            .actorUserId(admin.getId())
            .actorName("Precision Admin")
            .actorRole("[ADMIN]")
            .action("PRECISION_CHECK_2")
            .entityType("SYSTEM")
            .outcome(AuditOutcome.SUCCESS)
            .build());

        List<AuditLog> entries = auditLogRepository.findByOrganizationIdOrderBySequenceNumberAsc(org.getId());
        assertTrue(entries.size() >= 2);
        entries.forEach(e -> assertEquals(0, e.getCreatedAt().getNano(),
            "audit created_at must be second-precision so the hash chain stays verifiable across DB round-trips"));
        assertTrue(auditService.verifyChain(org.getId()).valid(),
            "hash chain must verify when created_at is stored at second precision");
    }

    @Test
    void rejectFlowCreatesNotificationAndAudit() throws Exception {
        UUID workflowId = createAndPublishApprovalWorkflow();
        mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterToken)
                .contentType(jsonMediaType())
                .content(toJson(new CreateRequestDto(
                    workflowId, dept.getId(), "Travel Expense", "Conference trip",
                    Map.of("amount", 500), false, null))))
            .andExpect(status().isCreated());

        MvcResult inboxRes = mockMvc.perform(get("/api/v1/tasks/my-inbox")
                .header("Authorization", "Bearer " + approverToken))
            .andExpect(status().isOk())
            .andReturn();
        UUID taskId = UUID.fromString(objectMapper.readTree(inboxRes.getResponse().getContentAsString())
            .path("data").path("items").get(0).path("id").asText());

        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/reject")
                .header("Authorization", "Bearer " + approverToken)
                .contentType(jsonMediaType())
                .content(toJson(new RejectTaskRequest("Budget exceeded", "Over cap", false))))
            .andExpect(status().isOk());

        drainNotificationOutbox();
        mockMvc.perform(get("/api/v1/notifications")
                .param("type", "REQUEST_REJECTED")
                .header("Authorization", "Bearer " + requesterToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(nnGte(1)));
    }


    private void drainNotificationOutbox() {
        var allowedRecipients = java.util.Set.of(admin.getId(), requester.getId(), approver.getId(), manager.getId(), otherOrgAdmin.getId());
        notificationOutboxRepository.findAll().stream()
            .filter(e -> e.getStatus() == com.flowforge.notification.NotificationOutboxStatus.PENDING)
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
                e.setProcessedAt(java.time.Instant.now());
                notificationOutboxRepository.save(e);
            });
    }
    private UUID createAndPublishApprovalWorkflow() throws Exception {
        WorkflowRequest wfReq = new WorkflowRequest(
            "Phase10 Approval " + UUID.randomUUID().toString().substring(0, 5),
            "P10_" + UUID.randomUUID().toString().substring(0, 5).toUpperCase(),
            "Phase 10 test workflow",
            "IT",
            new SlaConfigDto(24, 6, true),
            new FormDefinitionDto(null, "Request Form", "Details", List.of(
                new FormFieldDto(null, "amount", "Amount", FormFieldType.NUMBER, null, null, null, true, List.of(), null, 0)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 0, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "approve", "Approver Review", null, StepType.APPROVAL, 1,
                    AssigneeType.USER, RoleName.APPROVER, approver.getId(), null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 120),
                new WorkflowStepDto(null, "end", "End", null, StepType.END, 2, null, null, null, null, null, null, true, true, null, 0, 240)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approve", "Submit", TransitionRouteType.NEXT, null, 0),
                new WorkflowTransitionDto(null, "approve", "end", "Approve", TransitionRouteType.NEXT, null, 1)
            )
        );
        MvcResult createRes = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(jsonMediaType())
                .content(toJson(wfReq)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID wfId = extractId(createRes);

        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
        return wfId;
    }

    private User createUser(Organization targetOrg, Department targetDept, String name, String email, RoleName roleName) {
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User u = new User();
        u.setOrganization(targetOrg);
        u.setDepartment(targetDept);
        u.setFullName(name);
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        u.setActive(true);
        u.setRoles(Set.of(role));
        return userRepository.save(u);
    }

    private String login(String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(jsonMediaType())
                .content(toJson(Map.of("email", email, "password", TEST_PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode root = objectMapper.readTree(res.getResponse().getContentAsString());
        return root.path("data").path("accessToken").asText();
    }

    private UUID extractId(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(root.path("data").path("id").asText());
    }

    @NonNull
    private static Matcher<Integer> nnGte(int min) {
        return Objects.requireNonNull(greaterThanOrEqualTo(min));
    }

    @NonNull
    private MediaType jsonMediaType() {
        return Objects.requireNonNull(MediaType.APPLICATION_JSON);
    }

    @NonNull
    private String toJson(Object value) throws Exception {
        return NullSafe.text(objectMapper.writeValueAsString(value));
    }
}
