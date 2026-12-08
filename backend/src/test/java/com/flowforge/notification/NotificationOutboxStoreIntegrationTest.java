package com.flowforge.notification;

import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.notification.dto.NotificationOutboxPayload;
import com.flowforge.notification.entity.NotificationOutboxEvent;
import com.flowforge.notification.repository.NotificationOutboxEventRepository;
import com.flowforge.notification.service.NotificationOutboxStore;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class NotificationOutboxStoreIntegrationTest {

    @Autowired private NotificationOutboxStore outboxStore;
    @Autowired private NotificationOutboxEventRepository outboxRepository;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private PlatformTransactionManager txManager;

    @Test
    void payloadRoundTripPreservesNullableInvitationFields() {
        UUID orgId = UUID.randomUUID();
        FlowForgeNotificationEvent event = FlowForgeNotificationEvent.builder()
            .organizationId(orgId)
            .recipientUserId(null)
            .recipientEmail("invitee@example.com")
            .recipientName("invitee@example.com")
            .type(NotificationType.USER_INVITED)
            .priority(NotificationPriority.NORMAL)
            .title("Invited")
            .message("Join us")
            .actionUrl("http://localhost/invite?t=abc")
            .dedupKey("invite:123")
            .emailTemplate("INVITATION")
            .emailSubject("Invitation")
            .sendEmail(true)
            .critical(false)
            .build();

        NotificationOutboxPayload payload = outboxStore.toPayload(event);
        String json = outboxStore.writePayload(payload);
        NotificationOutboxPayload restored = outboxStore.readPayload(json);

        assertThat(restored.payloadVersion()).isEqualTo(NotificationOutboxPayload.VERSION_1);
        assertThat(restored.eventType()).isEqualTo(NotificationOutboxPayload.EVENT_TYPE_NOTIFICATION_REQUESTED);
        assertThat(restored.organizationId()).isEqualTo(orgId);
        assertThat(restored.recipientUserId()).isNull();
        assertThat(restored.recipientEmail()).isEqualTo("invitee@example.com");
        assertThat(restored.recipientName()).isEqualTo("invitee@example.com");
        assertThat(restored.type()).isEqualTo(NotificationType.USER_INVITED);
        assertThat(restored.relatedRequestId()).isNull();
        assertThat(restored.relatedTaskId()).isNull();
        assertThat(restored.relatedWorkflowId()).isNull();
        assertThat(restored.dedupKey()).isEqualTo("invite:123");
        assertThat(restored.sendEmail()).isTrue();
        assertThat(restored.critical()).isFalse();
    }

    @Test
    void eventKeyIsDeterministicAndCollisionSafeByRecipientAndType() {
        UUID orgId = UUID.randomUUID();
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        NotificationOutboxPayload a1 = payload(orgId, userA, NotificationType.TASK_ASSIGNED, "dedup-1");
        NotificationOutboxPayload a1b = payload(orgId, userA, NotificationType.TASK_ASSIGNED, "dedup-1");
        NotificationOutboxPayload b = payload(orgId, userB, NotificationType.TASK_ASSIGNED, "dedup-1");
        NotificationOutboxPayload aType = payload(orgId, userA, NotificationType.REQUEST_APPROVED, "dedup-1");

        String k1 = outboxStore.buildEventKey(a1);
        String k1b = outboxStore.buildEventKey(a1b);
        String kB = outboxStore.buildEventKey(b);
        String kType = outboxStore.buildEventKey(aType);

        assertThat(k1).isEqualTo(k1b);
        assertThat(k1).isNotEqualTo(kB);
        assertThat(k1).isNotEqualTo(kType);
        assertThat(k1).startsWith("noe_");
        assertThat(k1.length()).isLessThanOrEqualTo(160);
    }

    @Test
    void sameLogicalEventKeyIsOrganizationScoped() {
        Organization orgA = newOrg("Outbox Org A");
        Organization orgB = newOrg("Outbox Org B");
        UUID recipient = UUID.randomUUID();
        String dedup = "cross-org:" + UUID.randomUUID();
        FlowForgeNotificationEvent eventA = event(orgA.getId(), recipient, NotificationType.SYSTEM_ALERT, dedup);
        FlowForgeNotificationEvent eventB = event(orgB.getId(), recipient, NotificationType.SYSTEM_ALERT, dedup);
        String keyA = outboxStore.buildEventKey(outboxStore.toPayload(eventA));
        String keyB = outboxStore.buildEventKey(outboxStore.toPayload(eventB));

        TransactionTemplate tt = new TransactionTemplate(txManager);
        tt.executeWithoutResult(s -> outboxStore.enqueue(eventA));
        tt.executeWithoutResult(s -> outboxStore.enqueue(eventB));

        assertThat(keyA).isNotEqualTo(keyB);
        assertThat(outboxRepository.existsByOrganizationIdAndEventKey(orgA.getId(), keyA)).isTrue();
        assertThat(outboxRepository.existsByOrganizationIdAndEventKey(orgB.getId(), keyB)).isTrue();
        assertThat(outboxRepository.existsByOrganizationIdAndEventKey(orgA.getId(), keyB)).isFalse();
        assertThat(outboxRepository.existsByOrganizationIdAndEventKey(orgB.getId(), keyA)).isFalse();
    }

    @Test
    void outboxPersistenceParticipatesInCallerTransactionAndRollsBack() {
        Organization org = newOrg("Outbox Tx");
        UUID recipient = UUID.randomUUID();
        String dedup = "tx-rollback:" + UUID.randomUUID();
        FlowForgeNotificationEvent event = FlowForgeNotificationEvent.builder()
            .organizationId(org.getId())
            .recipientUserId(recipient)
            .recipientEmail("u@example.com")
            .recipientName("User")
            .type(NotificationType.SYSTEM_ALERT)
            .priority(NotificationPriority.NORMAL)
            .title("t")
            .message("m")
            .dedupKey(dedup)
            .critical(true)
            .build();

        TransactionTemplate tt = new TransactionTemplate(txManager);
        tt.executeWithoutResult(status -> {
            outboxStore.enqueue(event);
            status.setRollbackOnly();
        });

        NotificationOutboxPayload payload = outboxStore.toPayload(event);
        String key = outboxStore.buildEventKey(payload);
        assertThat(outboxRepository.existsByOrganizationIdAndEventKey(org.getId(), key)).isFalse();

        tt.executeWithoutResult(status -> outboxStore.enqueue(event));
        assertThat(outboxRepository.existsByOrganizationIdAndEventKey(org.getId(), key)).isTrue();
    }

    @Test
    void duplicateLogicalEventIsNoOpAndDifferentValidEventsAreStored() throws Exception {
        Organization org = newOrg("Outbox Dedup");
        UUID recipient = UUID.randomUUID();
        FlowForgeNotificationEvent same = event(org.getId(), recipient, NotificationType.TASK_ASSIGNED, "task-assigned:" + UUID.randomUUID());
        FlowForgeNotificationEvent sameReplay = FlowForgeNotificationEvent.builder()
            .organizationId(same.getOrganizationId()).recipientUserId(same.getRecipientUserId())
            .recipientEmail(same.getRecipientEmail()).recipientName(same.getRecipientName())
            .type(same.getType()).priority(same.getPriority()).title(same.getTitle()).message(same.getMessage())
            .dedupKey(same.getDedupKey()).actionUrl("/x").build();
        FlowForgeNotificationEvent differentReassignment = event(org.getId(), recipient, NotificationType.TASK_REASSIGNED,
            "task-reassigned:" + UUID.randomUUID() + ":" + recipient);
        FlowForgeNotificationEvent differentRoleChange = event(org.getId(), recipient, NotificationType.USER_ROLE_CHANGED,
            "user-roles:" + recipient + ":abc123");
        FlowForgeNotificationEvent differentRoleChange2 = event(org.getId(), recipient, NotificationType.USER_ROLE_CHANGED,
            "user-roles:" + recipient + ":def456");

        TransactionTemplate tt = new TransactionTemplate(txManager);
        tt.executeWithoutResult(s -> outboxStore.enqueue(same));
        tt.executeWithoutResult(s -> outboxStore.enqueue(sameReplay));
        tt.executeWithoutResult(s -> outboxStore.enqueue(differentReassignment));
        tt.executeWithoutResult(s -> outboxStore.enqueue(differentRoleChange));
        tt.executeWithoutResult(s -> outboxStore.enqueue(differentRoleChange2));

        List<NotificationOutboxEvent> rows = outboxRepository.findAll().stream()
            .filter(r -> org.getId().equals(r.getOrganizationId()))
            .toList();
        assertThat(rows).hasSize(4);
    }

    @Test
    void concurrentSameKeyEnqueueCreatesExactlyOneRow() throws Exception {
        Organization org = newOrg("Outbox Concurrent");
        UUID recipient = UUID.randomUUID();
        String dedup = "same-key:" + UUID.randomUUID();
        FlowForgeNotificationEvent event = event(org.getId(), recipient, NotificationType.SYSTEM_ALERT, dedup);
        String key = outboxStore.buildEventKey(outboxStore.toPayload(event));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Boolean> task = () -> {
            ready.countDown();
            assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
            TransactionTemplate tt = new TransactionTemplate(txManager);
            tt.executeWithoutResult(status -> outboxStore.enqueue(event));
            return true;
        };
        Future<Boolean> f1 = pool.submit(task);
        Future<Boolean> f2 = pool.submit(task);
        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        assertThat(f1.get(10, TimeUnit.SECONDS)).isTrue();
        assertThat(f2.get(10, TimeUnit.SECONDS)).isTrue();
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        long count = outboxRepository.findAll().stream()
            .filter(r -> org.getId().equals(r.getOrganizationId()) && key.equals(r.getEventKey()))
            .count();
        assertThat(count).isEqualTo(1);
    }

    private FlowForgeNotificationEvent event(UUID orgId, UUID recipientId, NotificationType type, String dedupKey) {
        return FlowForgeNotificationEvent.builder()
            .organizationId(orgId)
            .recipientUserId(recipientId)
            .recipientEmail("r@example.com")
            .recipientName("Recipient")
            .type(type)
            .priority(NotificationPriority.NORMAL)
            .title("Title")
            .message("Message")
            .actionUrl("/x")
            .dedupKey(dedupKey)
            .build();
    }

    private NotificationOutboxPayload payload(UUID orgId, UUID recipientId, NotificationType type, String dedupKey) {
        return new NotificationOutboxPayload(
            NotificationOutboxPayload.VERSION_1,
            NotificationOutboxPayload.EVENT_TYPE_NOTIFICATION_REQUESTED,
            orgId,
            recipientId,
            "r@example.com",
            "Recipient",
            type,
            NotificationPriority.NORMAL,
            "Title",
            "Message",
            null,
            null,
            null,
            "/x",
            dedupKey,
            null,
            null,
            null,
            false,
            false
        );
    }

    private Organization newOrg(String name) {
        String suf = UUID.randomUUID().toString().substring(0, 8);
        Organization org = new Organization();
        org.setName(name + " " + suf);
        org.setSlug((name.toLowerCase().replace(' ', '-') + "-" + suf));
        org.setStatus(OrganizationStatus.ACTIVE);
        org.setCreatedAt(Instant.now());
        org.setUpdatedAt(Instant.now());
        return organizationRepository.save(org);
    }
}
