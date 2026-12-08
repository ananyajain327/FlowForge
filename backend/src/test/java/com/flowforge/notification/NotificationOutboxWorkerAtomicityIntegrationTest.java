package com.flowforge.notification;

import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.notification.entity.EmailDeliveryJob;
import com.flowforge.notification.entity.NotificationOutboxEvent;
import com.flowforge.notification.repository.EmailDeliveryJobRepository;
import com.flowforge.notification.repository.NotificationOutboxEventRepository;
import com.flowforge.notification.repository.NotificationRepository;
import com.flowforge.notification.service.NotificationOutboxStore;
import com.flowforge.notification.service.NotificationOutboxWorker;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.util.Locale;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
    "flowforge.notification-outbox.scheduler-enabled=false",
    "flowforge.notification-outbox.claim-batch-size=100",
    "flowforge.notification-outbox.retry-delay-seconds=0",
    "flowforge.notification-outbox.retry-max-delay-seconds=0"
})
class NotificationOutboxWorkerAtomicityIntegrationTest {

    @Autowired private NotificationOutboxWorker worker;
    @Autowired private NotificationOutboxStore outboxStore;
    @Autowired private NotificationOutboxEventRepository outboxRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private EmailDeliveryJobRepository emailJobRepository;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;

    @BeforeEach
    void cleanOutbox() {
        outboxRepository.deleteAll();
    }

    @Test
    void workerProcessesSendEmailTrueAndEnqueuesEmailJob() {
        Organization org = newOrg("Worker Email Enabled");
        User recipient = newUser(org, "worker-email@example.com");
        String dedupKey = "worker-email:" + UUID.randomUUID();
        FlowForgeNotificationEvent event = event(org.getId(), recipient.getId(), recipient.getEmail(),
            recipient.getFullName(), dedupKey, NotificationType.TASK_ASSIGNED, true);
        String eventKey = outboxStore.buildEventKey(outboxStore.toPayload(event));

        outboxStore.enqueue(event);
        assertThat(worker.processPendingEvents()).isEqualTo(1);

        NotificationOutboxEvent stored = rowFor(org.getId(), eventKey);
        assertThat(stored.getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSED);
        assertThat(notificationRepository.countByOrganizationIdAndRecipientUserIdAndReadFalse(
            org.getId(), recipient.getId())).isEqualTo(1);
        assertThat(emailJob(org.getId(), "email:" + dedupKey)).isPresent();
    }

    @Test
    void notificationEmailJobAndProcessedStatusCommitAtomically() {
        Organization org = newOrg("Worker Atomic Commit");
        User recipient = newUser(org, "worker-atomic@example.com");
        String dedupKey = "worker-atomic:" + UUID.randomUUID();
        FlowForgeNotificationEvent event = event(org.getId(), recipient.getId(), recipient.getEmail(),
            recipient.getFullName(), dedupKey, NotificationType.REQUEST_APPROVED, true);
        String eventKey = outboxStore.buildEventKey(outboxStore.toPayload(event));

        outboxStore.enqueue(event);
        assertThat(worker.processPendingEvents()).isEqualTo(1);

        NotificationOutboxEvent stored = rowFor(org.getId(), eventKey);
        assertThat(stored.getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSED);
        assertThat(stored.getProcessedAt()).isNotNull();
        assertThat(stored.getClaimToken()).isNull();
        assertThat(notificationRepository.findAll().stream()
            .filter(notification -> org.getId().equals(notification.getOrganizationId()))
            .filter(notification -> recipient.getId().equals(notification.getRecipientUserId()))
            .filter(notification -> dedupKey.equals(notification.getDedupKey()))
            .count()).isEqualTo(1);

        EmailDeliveryJob emailJob = emailJob(org.getId(), "email:" + dedupKey).orElseThrow();
        assertThat(emailJob.getStatus()).isEqualTo(EmailDeliveryStatus.PENDING);
        assertThat(emailJob.getRecipientEmail()).isEqualTo(recipient.getEmail().toLowerCase(Locale.ROOT));
    }

    @Test
    void emailOnlyInvitationWithNullRecipientIsProcessed() {
        Organization org = newOrg("Worker Email Only");
        String dedupKey = "invite:" + UUID.randomUUID();
        FlowForgeNotificationEvent event = FlowForgeNotificationEvent.builder()
            .organizationId(org.getId())
            .recipientUserId(null)
            .recipientEmail("invitee-" + UUID.randomUUID() + "@example.com")
            .recipientName("Invitee")
            .type(NotificationType.USER_INVITED)
            .priority(NotificationPriority.NORMAL)
            .title("Invitation")
            .message("Join FlowForge")
            .actionUrl("/invite")
            .dedupKey(dedupKey)
            .emailTemplate("INVITATION")
            .emailSubject("Invitation")
            .sendEmail(true)
            .build();
        String eventKey = outboxStore.buildEventKey(outboxStore.toPayload(event));

        outboxStore.enqueue(event);
        assertThat(worker.processPendingEvents()).isEqualTo(1);

        NotificationOutboxEvent stored = rowFor(org.getId(), eventKey);
        assertThat(stored.getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSED);
        assertThat(notificationRepository.findAll().stream()
            .filter(notification -> org.getId().equals(notification.getOrganizationId()))
            .count()).isZero();
        assertThat(emailJob(org.getId(), "email:" + dedupKey)).isPresent();
    }

    private java.util.Optional<EmailDeliveryJob> emailJob(UUID organizationId, String dedupKey) {
        return emailJobRepository.findAll().stream()
            .filter(job -> organizationId.equals(job.getOrganizationId()))
            .filter(job -> dedupKey.equals(job.getDedupKey()))
            .findFirst();
    }

    private FlowForgeNotificationEvent event(
        UUID orgId,
        UUID recipientId,
        String recipientEmail,
        String recipientName,
        String dedupKey,
        NotificationType type,
        boolean sendEmail
    ) {
        return FlowForgeNotificationEvent.builder()
            .organizationId(orgId)
            .recipientUserId(recipientId)
            .recipientEmail(recipientEmail)
            .recipientName(recipientName)
            .type(type)
            .priority(NotificationPriority.NORMAL)
            .title("Worker atomicity test")
            .message("Worker atomicity message")
            .dedupKey(dedupKey)
            .actionUrl("/tasks")
            .sendEmail(sendEmail)
            .build();
    }

    private NotificationOutboxEvent rowFor(UUID orgId, String eventKey) {
        return outboxRepository.findAll().stream()
            .filter(row -> orgId.equals(row.getOrganizationId()) && eventKey.equals(row.getEventKey()))
            .findFirst()
            .orElseThrow();
    }

    private Organization newOrg(String name) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Organization org = new Organization();
        org.setName(name + " " + suffix);
        org.setSlug(name.toLowerCase().replace(' ', '-') + "-" + suffix);
        org.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.save(org);
    }

    private User newUser(Organization org, String email) {
        User user = new User();
        user.setOrganization(org);
        user.setFullName("Worker Atomic Recipient");
        user.setEmail(UUID.randomUUID() + "-" + email);
        user.setPasswordHash("test-password-hash");
        user.setActive(true);
        return userRepository.save(user);
    }
}
