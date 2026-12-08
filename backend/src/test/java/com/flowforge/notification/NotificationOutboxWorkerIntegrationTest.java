package com.flowforge.notification;

import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.notification.dto.NotificationOutboxPayload;
import com.flowforge.notification.entity.NotificationOutboxEvent;
import com.flowforge.notification.repository.NotificationOutboxEventRepository;
import com.flowforge.notification.repository.NotificationRepository;
import com.flowforge.notification.service.NotificationOutboxProcessor;
import com.flowforge.notification.service.NotificationOutboxStore;
import com.flowforge.notification.service.NotificationOutboxWorker;
import com.flowforge.notification.service.NotificationOutboxWorkerStore;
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

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
    "flowforge.notification-outbox.scheduler-enabled=false",
    "flowforge.notification-outbox.claim-batch-size=100",
    "flowforge.notification-outbox.retry-delay-seconds=0",
    "flowforge.notification-outbox.retry-max-delay-seconds=0"
})
class NotificationOutboxWorkerIntegrationTest {

    @Autowired private NotificationOutboxWorker worker;
    @Autowired private NotificationOutboxWorkerStore workerStore;
    @Autowired private NotificationOutboxProcessor processor;
    @Autowired private NotificationOutboxStore outboxStore;
    @Autowired private NotificationOutboxEventRepository outboxRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;

    @BeforeEach
    void cleanOutbox() {
        outboxRepository.deleteAll();
    }

    @Test
    void claimsPendingEventProcessesSideEffectsAndMarksProcessed() {
        Organization org = newOrg("Worker Process");
        User recipient = newUser(org, "worker-process@example.com");
        FlowForgeNotificationEvent event = event(org.getId(), recipient.getId(), "worker-process:" + UUID.randomUUID());
        String eventKey = outboxStore.buildEventKey(outboxStore.toPayload(event));

        outboxStore.enqueue(event);
        assertThat(worker.processPendingEvents()).isEqualTo(1);

        NotificationOutboxEvent stored = rowFor(org.getId(), eventKey);
        assertThat(stored.getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSED);
        assertThat(stored.getProcessedAt()).isNotNull();
        assertThat(stored.getClaimToken()).isNull();
        assertThat(stored.getProcessingStartedAt()).isNull();
        assertThat(stored.getRetryCount()).isZero();
        assertThat(stored.getLastError()).isNull();
        assertThat(notificationRepository.countByOrganizationIdAndRecipientUserIdAndReadFalse(
            org.getId(), recipient.getId())).isEqualTo(1);
    }

    @Test
    void failedProcessingRetriesThenBecomesPermanentFailure() {
        Organization org = newOrg("Worker Failure");
        UUID recipient = UUID.randomUUID();
        NotificationOutboxEvent stored = newRow(
            org.getId(),
            recipient,
            "{not-valid-json",
            "failure:" + UUID.randomUUID(),
            2
        );
        outboxRepository.saveAndFlush(stored);

        assertThat(worker.processPendingEvents()).isEqualTo(1);
        NotificationOutboxEvent retrying = outboxRepository.findById(stored.getId()).orElseThrow();
        assertThat(retrying.getStatus()).isEqualTo(NotificationOutboxStatus.RETRYING);
        assertThat(retrying.getRetryCount()).isEqualTo(1);
        assertThat(retrying.getClaimToken()).isNull();
        assertThat(retrying.getProcessingStartedAt()).isNull();
        assertThat(retrying.getLastError()).isNotBlank();
        assertThat(retrying.getNextRetryAt()).isNotNull();

        assertThat(worker.processPendingEvents()).isEqualTo(1);
        NotificationOutboxEvent failed = outboxRepository.findById(stored.getId()).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(NotificationOutboxStatus.FAILED);
        assertThat(failed.getRetryCount()).isEqualTo(2);
        assertThat(failed.getNextRetryAt()).isNull();
    }

    @Test
    void finalizationRequiresMatchingClaimTokenAndRecoversStaleClaims() {
        Organization org = newOrg("Worker Claim");
        User recipient = newUser(org, "worker-claim@example.com");
        NotificationOutboxEvent claimed = newRow(
            org.getId(),
            recipient.getId(),
            payloadJson(org.getId(), recipient.getId(), "claim:" + UUID.randomUUID()),
            "claim:" + UUID.randomUUID(),
            3
        );
        outboxRepository.saveAndFlush(claimed);

        var claimedEvents = workerStore.claimDueEvents("claim-a");
        assertThat(claimedEvents).hasSize(1);
        UUID claimedId = claimedEvents.get(0).getId();
        assertThat(claimedEvents.get(0).getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSING);
        assertThat(claimedEvents.get(0).getClaimToken()).isEqualTo("claim-a");

        assertThat(workerStore.markProcessed(claimedId, "wrong-token", Instant.now())).isFalse();
        assertThat(outboxRepository.findById(claimedId).orElseThrow().getStatus())
            .isEqualTo(NotificationOutboxStatus.PROCESSING);
        assertThat(workerStore.markProcessed(claimedId, "claim-a", Instant.now())).isTrue();
        assertThat(outboxRepository.findById(claimedId).orElseThrow().getStatus())
            .isEqualTo(NotificationOutboxStatus.PROCESSED);

        NotificationOutboxEvent stale = newRow(
            org.getId(),
            recipient.getId(),
            payloadJson(org.getId(), recipient.getId(), "stale:" + UUID.randomUUID()),
            "stale:" + UUID.randomUUID(),
            3
        );
        stale.setStatus(NotificationOutboxStatus.PROCESSING);
        stale.setClaimToken("stale-claim");
        stale.setProcessingStartedAt(Instant.now().minusSeconds(3600));
        outboxRepository.saveAndFlush(stale);

        assertThat(worker.processPendingEvents()).isEqualTo(1);
        NotificationOutboxEvent recovered = outboxRepository.findById(stale.getId()).orElseThrow();
        assertThat(recovered.getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSED);
        assertThat(recovered.getProcessedAt()).isNotNull();
        assertThat(recovered.getClaimToken()).isNull();
    }

    @Test
    void twoConcurrentWorkersClaimingSameEventExactlyOneWins() throws Exception {
        Organization org = newOrg("Worker Claim Race");
        User recipient = newUser(org, "claim-race@example.com");
        FlowForgeNotificationEvent event = event(org.getId(), recipient.getId(), "claim-race:" + UUID.randomUUID());
        outboxStore.enqueue(event);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<List<NotificationOutboxEvent>> first = pool.submit(claimTask("claim-race-a", ready, start));
            Future<List<NotificationOutboxEvent>> second = pool.submit(claimTask("claim-race-b", ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<NotificationOutboxEvent> firstClaimed = first.get(10, TimeUnit.SECONDS);
            List<NotificationOutboxEvent> secondClaimed = second.get(10, TimeUnit.SECONDS);
            assertThat(firstClaimed.size() + secondClaimed.size()).isEqualTo(1);

            NotificationOutboxEvent claimed = firstClaimed.isEmpty() ? secondClaimed.get(0) : firstClaimed.get(0);
            String winningToken = firstClaimed.isEmpty() ? "claim-race-b" : "claim-race-a";
            assertThat(claimed.getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSING);
            assertThat(claimed.getClaimToken()).isEqualTo(winningToken);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void staleRecoveryIncrementsRetryCountAndRemainsRetryingBelowMax() {
        Organization org = newOrg("Worker Stale Count");
        User recipient = newUser(org, "stale-count@example.com");
        NotificationOutboxEvent stale = newRow(
            org.getId(),
            recipient.getId(),
            payloadJson(org.getId(), recipient.getId(), "stale-count:" + UUID.randomUUID()),
            "stale-count:" + UUID.randomUUID(),
            3
        );
        stale.setStatus(NotificationOutboxStatus.PROCESSING);
        stale.setClaimToken("stale-count-claim");
        stale.setProcessingStartedAt(Instant.now().minusSeconds(3600));
        outboxRepository.saveAndFlush(stale);

        assertThat(workerStore.recoverStaleEvents()).isEqualTo(1);

        NotificationOutboxEvent recovered = outboxRepository.findById(stale.getId()).orElseThrow();
        assertThat(recovered.getStatus()).isEqualTo(NotificationOutboxStatus.RETRYING);
        assertThat(recovered.getRetryCount()).isEqualTo(1);
        assertThat(recovered.getNextRetryAt()).isNotNull();
        assertThat(recovered.getClaimToken()).isNull();
        assertThat(recovered.getProcessingStartedAt()).isNull();
    }

    @Test
    void repeatedStaleRecoveryEventuallyFailsAtMaxRetries() {
        Organization org = newOrg("Worker Stale Max");
        User recipient = newUser(org, "stale-max@example.com");
        NotificationOutboxEvent stale = newRow(
            org.getId(),
            recipient.getId(),
            payloadJson(org.getId(), recipient.getId(), "stale-max:" + UUID.randomUUID()),
            "stale-max:" + UUID.randomUUID(),
            3
        );
        stale.setStatus(NotificationOutboxStatus.PROCESSING);
        stale.setClaimToken("stale-max-0");
        stale.setProcessingStartedAt(Instant.now().minusSeconds(3600));
        outboxRepository.saveAndFlush(stale);

        for (int recovery = 1; recovery <= 3; recovery++) {
            if (recovery > 1) {
                NotificationOutboxEvent current = outboxRepository.findById(stale.getId()).orElseThrow();
                current.setStatus(NotificationOutboxStatus.PROCESSING);
                current.setClaimToken("stale-max-" + recovery);
                current.setProcessingStartedAt(Instant.now().minusSeconds(3600));
                current.setNextRetryAt(null);
                outboxRepository.saveAndFlush(current);
            }

            assertThat(workerStore.recoverStaleEvents()).isEqualTo(1);
            NotificationOutboxEvent recovered = outboxRepository.findById(stale.getId()).orElseThrow();
            assertThat(recovered.getRetryCount()).isEqualTo(recovery);
            if (recovery < 3) {
                assertThat(recovered.getStatus()).isEqualTo(NotificationOutboxStatus.RETRYING);
                assertThat(recovered.getNextRetryAt()).isNotNull();
            } else {
                assertThat(recovered.getStatus()).isEqualTo(NotificationOutboxStatus.FAILED);
                assertThat(recovered.getNextRetryAt()).isNull();
            }
        }
    }

    @Test
    void concurrentStaleRecoveryIncrementsSameClaimOnlyOnce() throws Exception {
        Organization org = newOrg("Worker Stale Race");
        User recipient = newUser(org, "stale-race@example.com");
        NotificationOutboxEvent stale = newRow(
            org.getId(),
            recipient.getId(),
            payloadJson(org.getId(), recipient.getId(), "stale-race:" + UUID.randomUUID()),
            "stale-race:" + UUID.randomUUID(),
            5
        );
        stale.setStatus(NotificationOutboxStatus.PROCESSING);
        stale.setClaimToken("stale-race-claim");
        stale.setProcessingStartedAt(Instant.now().minusSeconds(3600));
        outboxRepository.saveAndFlush(stale);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<Integer> recoveryTask = () -> {
                ready.countDown();
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return workerStore.recoverStaleEvents();
            };
            Future<Integer> first = pool.submit(recoveryTask);
            Future<Integer> second = pool.submit(recoveryTask);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            assertThat(first.get(10, TimeUnit.SECONDS) + second.get(10, TimeUnit.SECONDS)).isEqualTo(1);
            NotificationOutboxEvent recovered = outboxRepository.findById(stale.getId()).orElseThrow();
            assertThat(recovered.getStatus()).isEqualTo(NotificationOutboxStatus.RETRYING);
            assertThat(recovered.getRetryCount()).isEqualTo(1);
            assertThat(recovered.getClaimToken()).isNull();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void staleRecoveryDoesNotOverwriteNewerActiveClaim() {
        Organization org = newOrg("Worker Fresh Claim");
        User recipient = newUser(org, "fresh-claim@example.com");

        NotificationOutboxEvent stale = newRow(
            org.getId(),
            recipient.getId(),
            payloadJson(org.getId(), recipient.getId(), "fresh-stale:" + UUID.randomUUID()),
            "fresh-stale:" + UUID.randomUUID(),
            3
        );
        stale.setStatus(NotificationOutboxStatus.PROCESSING);
        stale.setClaimToken("stale-claim");
        stale.setProcessingStartedAt(Instant.now().minusSeconds(3600));
        outboxRepository.saveAndFlush(stale);

        NotificationOutboxEvent fresh = newRow(
            org.getId(),
            recipient.getId(),
            payloadJson(org.getId(), recipient.getId(), "fresh-active:" + UUID.randomUUID()),
            "fresh-active:" + UUID.randomUUID(),
            3
        );
        Instant freshStartedAt = Instant.now();
        fresh.setStatus(NotificationOutboxStatus.PROCESSING);
        fresh.setClaimToken("fresh-claim");
        fresh.setProcessingStartedAt(freshStartedAt);
        outboxRepository.saveAndFlush(fresh);

        assertThat(workerStore.recoverStaleEvents()).isEqualTo(1);

        NotificationOutboxEvent recoveredStale = outboxRepository.findById(stale.getId()).orElseThrow();
        assertThat(recoveredStale.getStatus()).isEqualTo(NotificationOutboxStatus.RETRYING);
        assertThat(recoveredStale.getRetryCount()).isEqualTo(1);

        NotificationOutboxEvent unchangedFresh = outboxRepository.findById(fresh.getId()).orElseThrow();
        assertThat(unchangedFresh.getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSING);
        assertThat(unchangedFresh.getClaimToken()).isEqualTo("fresh-claim");
        assertThat(unchangedFresh.getRetryCount()).isZero();
        assertThat(unchangedFresh.getProcessingStartedAt()).isCloseTo(freshStartedAt, within(1, ChronoUnit.MILLIS));
    }

    @Test
    void oldClaimTokenCannotFinalizeAfterNewerClaimReplacesIt() {
        Organization org = newOrg("Worker Token Race");
        User recipient = newUser(org, "token-race@example.com");
        NotificationOutboxEvent row = newRow(
            org.getId(),
            recipient.getId(),
            payloadJson(org.getId(), recipient.getId(), "token-race:" + UUID.randomUUID()),
            "token-race:" + UUID.randomUUID(),
            3
        );
        outboxRepository.saveAndFlush(row);

        List<NotificationOutboxEvent> firstClaim = workerStore.claimDueEvents("old-token");
        assertThat(firstClaim).hasSize(1);
        UUID eventId = firstClaim.get(0).getId();

        NotificationOutboxEvent staleOldClaim = outboxRepository.findById(eventId).orElseThrow();
        staleOldClaim.setProcessingStartedAt(Instant.now().minusSeconds(3600));
        outboxRepository.saveAndFlush(staleOldClaim);
        assertThat(workerStore.recoverStaleEvents()).isEqualTo(1);

        List<NotificationOutboxEvent> secondClaim = workerStore.claimDueEvents("new-token");
        assertThat(secondClaim).hasSize(1);
        assertThat(secondClaim.get(0).getClaimToken()).isEqualTo("new-token");

        assertThat(workerStore.markProcessed(eventId, "old-token", Instant.now())).isFalse();
        NotificationOutboxEvent afterOldSuccess = outboxRepository.findById(eventId).orElseThrow();
        processor.recordFailure(afterOldSuccess, "old-token", new RuntimeException("old failure"));

        NotificationOutboxEvent afterOldFailure = outboxRepository.findById(eventId).orElseThrow();
        assertThat(afterOldFailure.getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSING);
        assertThat(afterOldFailure.getClaimToken()).isEqualTo("new-token");
        assertThat(afterOldFailure.getRetryCount()).isEqualTo(1);
        assertThat(workerStore.markProcessed(eventId, "new-token", Instant.now())).isTrue();
    }

    @Test
    void failedEventDoesNotPreventLaterBatchEventFromSucceeding() {
        Organization org = newOrg("Worker Batch Isolation");
        User recipient = newUser(org, "batch-isolation@example.com");
        NotificationOutboxEvent failed = newRow(
            org.getId(),
            recipient.getId(),
            "{not-valid-json",
            "batch-failure:" + UUID.randomUUID(),
            3
        );
        outboxRepository.saveAndFlush(failed);
        FlowForgeNotificationEvent successfulEvent = event(
            org.getId(), recipient.getId(), "batch-success:" + UUID.randomUUID());
        outboxStore.enqueue(successfulEvent);

        assertThat(worker.processPendingEvents()).isEqualTo(2);

        NotificationOutboxEvent failedAfter = outboxRepository.findById(failed.getId()).orElseThrow();
        assertThat(failedAfter.getStatus()).isEqualTo(NotificationOutboxStatus.RETRYING);
        assertThat(failedAfter.getRetryCount()).isEqualTo(1);
        assertThat(failedAfter.getLastError()).contains("IllegalArgumentException");

        String successfulKey = outboxStore.buildEventKey(outboxStore.toPayload(successfulEvent));
        assertThat(rowFor(org.getId(), successfulKey).getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSED);
        assertThat(notificationRepository.countByOrganizationIdAndRecipientUserIdAndReadFalse(
            org.getId(), recipient.getId())).isEqualTo(1);
    }

    @Test
    void unsupportedPayloadVersionAndEventTypeFailPredictably() {
        Organization org = newOrg("Worker Unsupported Payload");
        User recipient = newUser(org, "unsupported@example.com");

        NotificationOutboxEvent badVersion = newRow(
            org.getId(),
            recipient.getId(),
            payloadJsonFor(org.getId(), recipient.getId(), "bad-version:" + UUID.randomUUID(),
                NotificationOutboxPayload.EVENT_TYPE_NOTIFICATION_REQUESTED, 999),
            "bad-version:" + UUID.randomUUID(),
            3
        );
        badVersion.setPayloadVersion(999);
        outboxRepository.saveAndFlush(badVersion);

        NotificationOutboxEvent badEventType = newRow(
            org.getId(),
            recipient.getId(),
            payloadJsonFor(org.getId(), recipient.getId(), "bad-type:" + UUID.randomUUID(),
                "UNSUPPORTED_EVENT", 1),
            "bad-type:" + UUID.randomUUID(),
            3
        );
        badEventType.setEventType("UNSUPPORTED_EVENT");
        outboxRepository.saveAndFlush(badEventType);

        assertThat(worker.processPendingEvents()).isEqualTo(2);
        assertThat(outboxRepository.findById(badVersion.getId()).orElseThrow().getStatus())
            .isEqualTo(NotificationOutboxStatus.RETRYING);
        assertThat(outboxRepository.findById(badVersion.getId()).orElseThrow().getLastError())
            .contains("IllegalArgumentException");
        assertThat(outboxRepository.findById(badEventType.getId()).orElseThrow().getStatus())
            .isEqualTo(NotificationOutboxStatus.RETRYING);
        assertThat(outboxRepository.findById(badEventType.getId()).orElseThrow().getLastError())
            .contains("IllegalArgumentException");
        assertThat(notificationRepository.countByOrganizationIdAndRecipientUserIdAndReadFalse(
            org.getId(), recipient.getId())).isZero();

        assertThat(worker.processPendingEvents()).isEqualTo(2);
        assertThat(worker.processPendingEvents()).isEqualTo(2);
        assertThat(outboxRepository.findById(badVersion.getId()).orElseThrow().getStatus())
            .isEqualTo(NotificationOutboxStatus.FAILED);
        assertThat(outboxRepository.findById(badEventType.getId()).orElseThrow().getStatus())
            .isEqualTo(NotificationOutboxStatus.FAILED);
    }

    @Test
    void payloadOrganizationMismatchIsRejectedWithoutSideEffects() {
        Organization org = newOrg("Worker Org Mismatch");
        Organization otherOrg = newOrg("Worker Org Mismatch Other");
        User recipient = newUser(org, "org-mismatch@example.com");
        String dedupKey = "org-mismatch:" + UUID.randomUUID();
        NotificationOutboxEvent mismatched = newRow(
            org.getId(),
            recipient.getId(),
            payloadJsonFor(otherOrg.getId(), recipient.getId(), dedupKey,
                NotificationOutboxPayload.EVENT_TYPE_NOTIFICATION_REQUESTED, 1),
            dedupKey,
            3
        );
        outboxRepository.saveAndFlush(mismatched);

        assertThat(worker.processPendingEvents()).isEqualTo(1);

        NotificationOutboxEvent failed = outboxRepository.findById(mismatched.getId()).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(NotificationOutboxStatus.RETRYING);
        assertThat(failed.getRetryCount()).isEqualTo(1);
        assertThat(failed.getLastError()).contains("IllegalArgumentException");
        assertThat(notificationRepository.countByOrganizationIdAndRecipientUserIdAndReadFalse(
            org.getId(), recipient.getId())).isZero();
        assertThat(notificationRepository.countByOrganizationIdAndRecipientUserIdAndReadFalse(
            otherOrg.getId(), recipient.getId())).isZero();
    }

    private Callable<List<NotificationOutboxEvent>> claimTask(
        String claimToken,
        CountDownLatch ready,
        CountDownLatch start
    ) {
        return () -> {
            ready.countDown();
            assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
            return workerStore.claimDueEvents(claimToken);
        };
    }

    private FlowForgeNotificationEvent event(UUID orgId, UUID recipientId, String dedupKey) {
        return FlowForgeNotificationEvent.builder()
            .organizationId(orgId)
            .recipientUserId(recipientId)
            .recipientEmail("recipient@example.com")
            .recipientName("Recipient")
            .type(NotificationType.SYSTEM_ALERT)
            .priority(NotificationPriority.CRITICAL)
            .title("Worker test")
            .message("Worker test message")
            .dedupKey(dedupKey)
            .critical(true)
            .sendEmail(false)
            .build();
    }

    private String payloadJson(UUID orgId, UUID recipientId, String dedupKey) {
        return outboxStore.writePayload(outboxStore.toPayload(event(orgId, recipientId, dedupKey)));
    }

    private String payloadJsonFor(
        UUID orgId,
        UUID recipientId,
        String dedupKey,
        String eventType,
        int payloadVersion
    ) {
        NotificationOutboxPayload base = outboxStore.toPayload(event(orgId, recipientId, dedupKey));
        return outboxStore.writePayload(new NotificationOutboxPayload(
            payloadVersion,
            eventType,
            base.organizationId(),
            base.recipientUserId(),
            base.recipientEmail(),
            base.recipientName(),
            base.type(),
            base.priority(),
            base.title(),
            base.message(),
            base.relatedRequestId(),
            base.relatedTaskId(),
            base.relatedWorkflowId(),
            base.actionUrl(),
            base.dedupKey(),
            base.metadataSummary(),
            base.emailTemplate(),
            base.emailSubject(),
            base.critical(),
            base.sendEmail()
        ));
    }

    private NotificationOutboxEvent newRow(
        UUID orgId,
        UUID recipientId,
        String payloadJson,
        String dedupKey,
        int maxRetries
    ) {
        NotificationOutboxEvent outboxEvent = new NotificationOutboxEvent();
        outboxEvent.setOrganizationId(orgId);
        outboxEvent.setRecipientUserId(recipientId);
        outboxEvent.setNotificationType(NotificationType.SYSTEM_ALERT.name());
        outboxEvent.setEventType(NotificationOutboxPayload.EVENT_TYPE_NOTIFICATION_REQUESTED);
        outboxEvent.setPayloadVersion(NotificationOutboxPayload.VERSION_1);
        outboxEvent.setPayloadJson(payloadJson);
        outboxEvent.setEventKey("noe_test_" + UUID.randomUUID().toString().replace("-", ""));
        outboxEvent.setDedupKey(dedupKey);
        outboxEvent.setStatus(NotificationOutboxStatus.PENDING);
        outboxEvent.setRetryCount(0);
        outboxEvent.setMaxRetries(maxRetries);
        return outboxEvent;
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
        user.setFullName("Worker Recipient");
        user.setEmail(UUID.randomUUID() + "-" + email);
        user.setPasswordHash("test-password-hash");
        user.setActive(true);
        return userRepository.save(user);
    }
}
