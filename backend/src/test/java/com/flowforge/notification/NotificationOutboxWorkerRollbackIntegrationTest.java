package com.flowforge.notification;

import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.notification.email.EmailDeliveryService;
import com.flowforge.notification.entity.NotificationOutboxEvent;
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
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
    "flowforge.notification-outbox.scheduler-enabled=false",
    "flowforge.notification-outbox.claim-batch-size=100",
    "flowforge.notification-outbox.retry-delay-seconds=0",
    "flowforge.notification-outbox.retry-max-delay-seconds=0"
})
class NotificationOutboxWorkerRollbackIntegrationTest {

    @MockBean private EmailDeliveryService emailDeliveryService;

    @Autowired private NotificationOutboxWorker worker;
    @Autowired private NotificationOutboxStore outboxStore;
    @Autowired private NotificationOutboxEventRepository outboxRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;

    @BeforeEach
    void cleanOutbox() {
        Mockito.reset(emailDeliveryService);
        outboxRepository.deleteAll();
    }

    @Test
    void processingFailureAfterNotificationInsertRollsBackNotification() {
        Organization org = newOrg("Worker Rollback");
        User recipient = newUser(org, "worker-rollback@example.com");
        String dedupKey = "worker-rollback:" + UUID.randomUUID();
        FlowForgeNotificationEvent event = FlowForgeNotificationEvent.builder()
            .organizationId(org.getId())
            .recipientUserId(recipient.getId())
            .recipientEmail(recipient.getEmail())
            .recipientName(recipient.getFullName())
            .type(NotificationType.TASK_ASSIGNED)
            .priority(NotificationPriority.NORMAL)
            .title("Rollback test")
            .message("Rollback test message")
            .dedupKey(dedupKey)
            .actionUrl("/tasks")
            .sendEmail(true)
            .build();
        String eventKey = outboxStore.buildEventKey(outboxStore.toPayload(event));

        when(emailDeliveryService.enqueueEmail(
            any(), any(), any(), any(), any(), any(), any(), any()
        )).thenThrow(new RuntimeException("forced email enqueue failure"));

        outboxStore.enqueue(event);
        assertThat(worker.processPendingEvents()).isEqualTo(1);

        NotificationOutboxEvent stored = outboxRepository.findAll().stream()
            .filter(row -> org.getId().equals(row.getOrganizationId()) && eventKey.equals(row.getEventKey()))
            .findFirst()
            .orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(NotificationOutboxStatus.RETRYING);
        assertThat(stored.getRetryCount()).isEqualTo(1);
        assertThat(stored.getLastError()).contains("RuntimeException");
        assertThat(notificationRepository.countByOrganizationIdAndRecipientUserIdAndReadFalse(
            org.getId(), recipient.getId())).isZero();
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
        user.setFullName("Worker Rollback Recipient");
        user.setEmail(UUID.randomUUID() + "-" + email);
        user.setPasswordHash("test-password-hash");
        user.setActive(true);
        return userRepository.save(user);
    }
}
