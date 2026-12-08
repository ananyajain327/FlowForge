package com.flowforge.notification;

import com.flowforge.notification.email.EmailDeliveryJobStore;
import com.flowforge.notification.email.EmailDeliveryService;
import com.flowforge.notification.email.MailProperties;
import com.flowforge.notification.entity.EmailDeliveryJob;
import com.flowforge.notification.repository.EmailDeliveryJobRepository;
import jakarta.mail.internet.MimeMessage;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "flowforge.mail.scheduler-enabled=false")
class EmailOutboxConcurrencyIntegrationTest {

    @Autowired private EmailDeliveryService emailDeliveryService;

    @Autowired private EmailDeliveryJobRepository jobRepository;
    @Autowired private MailProperties mailProperties;
    @Autowired private EntityManager entityManager;

    @MockBean private JavaMailSender javaMailSender;
    @SpyBean private EmailDeliveryJobStore jobStore;

    private MimeMessage mimeMessage;

    @BeforeEach
    void setUp() {
        reset(javaMailSender, jobStore);
        jobRepository.deleteAll();
        jobRepository.flush();

        mailProperties.setEnabled(true);
        mailProperties.setMaxRetries(3);
        mailProperties.setRetryDelaySeconds(0);
        mailProperties.setClaimBatchSize(25);
        mailProperties.setProcessingTimeoutSeconds(300);

        mimeMessage = mock(MimeMessage.class);
        when(javaMailSender.createMimeMessage()).thenReturn(mimeMessage);
        doNothing().when(javaMailSender).send(any(MimeMessage.class));
    }

    @Test
    void twoWorkersClaimingSameJobOnlyOneWins() throws Exception {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob job = enqueue(orgId, "claim-once");

        List<List<EmailDeliveryJob>> results = runAllConcurrently(List.of(
            () -> jobStore.claimDueJobs("worker-a"),
            () -> jobStore.claimDueJobs("worker-b")
        ));

        long totalClaimed = results.stream().mapToLong(List::size).sum();
        assertEquals(1, totalClaimed);

        EmailDeliveryJob claimed = results.stream()
            .flatMap(List::stream)
            .findFirst()
            .orElseThrow();
        assertEquals(EmailDeliveryStatus.PROCESSING, claimed.getStatus());
        assertTrue("worker-a".equals(claimed.getClaimToken()) || "worker-b".equals(claimed.getClaimToken()));

        EmailDeliveryJob stored = jobRepository.findById(job.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.PROCESSING, stored.getStatus());
        assertEquals(claimed.getClaimToken(), stored.getClaimToken());
        assertNotNull(stored.getProcessingStartedAt());
    }

    @Test
    void concurrentSchedulerExecutionsDoNotDuplicateDelivery() throws Exception {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob first = enqueue(orgId, "scheduler-a");
        EmailDeliveryJob second = enqueue(orgId, "scheduler-b");
        mailProperties.setClaimBatchSize(2);

        AtomicInteger sends = new AtomicInteger();
        doAnswer(invocation -> {
            sends.incrementAndGet();
            return null;
        }).when(javaMailSender).send(any(MimeMessage.class));

        runAllConcurrently(List.of(
            () -> {
                emailDeliveryService.processPendingJobs();
                return null;
            },
            () -> {
                emailDeliveryService.processPendingJobs();
                return null;
            }
        ));

        assertEquals(2, sends.get());
        assertEquals(EmailDeliveryStatus.SENT,
            jobRepository.findById(first.getId()).orElseThrow().getStatus());
        assertEquals(EmailDeliveryStatus.SENT,
            jobRepository.findById(second.getId()).orElseThrow().getStatus());
    }

    @Test
    void retryRacingWithSchedulerStillDeliversOnce() throws Exception {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob job = enqueue(orgId, "retry-race");

        EmailDeliveryJob due = jobRepository.findById(job.getId()).orElseThrow();
        due.setStatus(EmailDeliveryStatus.RETRYING);
        due.setNextRetryAt(Instant.now().minusSeconds(1));
        jobRepository.saveAndFlush(due);

        AtomicInteger sends = new AtomicInteger();
        doAnswer(invocation -> {
            sends.incrementAndGet();
            return null;
        }).when(javaMailSender).send(any(MimeMessage.class));

        runAllConcurrently(List.of(
            () -> emailDeliveryService.processPendingJobs(),
            () -> emailDeliveryService.retryJob(job.getId(), orgId)
        ));

        assertEquals(1, sends.get());
        EmailDeliveryJob stored = jobRepository.findById(job.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.SENT, stored.getStatus());
    }

    @Test
    void smtpSuccessFollowedByDatabaseFailureLeavesJobProcessingForRecovery() throws Exception {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob job = enqueue(orgId, "commit-failure");

        doAnswer(invocation -> {
            return null;
        }).when(javaMailSender).send(any(MimeMessage.class));
        doThrow(new DataAccessResourceFailureException("simulated finalization failure"))
            .when(jobStore).markSent(eq(job.getId()), anyString(), any(Instant.class));

        int processed = emailDeliveryService.processPendingJobs();

        assertEquals(1, processed);
        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
        EmailDeliveryJob stored = jobRepository.findById(job.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.PROCESSING, stored.getStatus());
        assertNull(stored.getSentAt());
        assertNotNull(stored.getClaimToken());
    }

    @Test
    void smtpFailureSchedulesRetryThenDeliversOnNextRun() throws Exception {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob job = enqueue(orgId, "smtp-retry");

        doThrow(new MailSendException("SMTP unavailable"))
            .when(javaMailSender).send(any(MimeMessage.class));

        assertEquals(1, emailDeliveryService.processPendingJobs());
        EmailDeliveryJob retrying = jobRepository.findById(job.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.RETRYING, retrying.getStatus());
        assertEquals(1, retrying.getRetryCount());
        assertNotNull(retrying.getNextRetryAt());
        assertTrue(retrying.getLastError().contains("MailSendException"));

        doNothing().when(javaMailSender).send(any(MimeMessage.class));

        assertEquals(1, emailDeliveryService.processPendingJobs());
        EmailDeliveryJob sent = jobRepository.findById(job.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.SENT, sent.getStatus());
        assertEquals(1, sent.getRetryCount());
        assertNotNull(sent.getSentAt());
        assertNull(sent.getNextRetryAt());
    }

    @Test
    void staleProcessingJobIsRecoveredAndSentWithoutTouchingFreshProcessingJob() throws Exception {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob staleJob = enqueue(orgId, "stale");
        EmailDeliveryJob freshJob = enqueue(orgId, "fresh");

        EmailDeliveryJob stale = jobRepository.findById(staleJob.getId()).orElseThrow();
        stale.setStatus(EmailDeliveryStatus.PROCESSING);
        stale.setClaimToken("dead-worker");
        stale.setProcessingStartedAt(Instant.now().minusSeconds(600));
        jobRepository.saveAndFlush(stale);

        EmailDeliveryJob fresh = jobRepository.findById(freshJob.getId()).orElseThrow();
        fresh.setStatus(EmailDeliveryStatus.PROCESSING);
        fresh.setClaimToken("live-worker");
        fresh.setProcessingStartedAt(Instant.now());
        jobRepository.saveAndFlush(fresh);

        AtomicInteger sends = new AtomicInteger();
        doAnswer(invocation -> {
            sends.incrementAndGet();
            return null;
        }).when(javaMailSender).send(any(MimeMessage.class));

        assertEquals(1, emailDeliveryService.processPendingJobs());
        assertEquals(1, sends.get());

        EmailDeliveryJob recovered = jobRepository.findById(staleJob.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.SENT, recovered.getStatus());
        assertNull(recovered.getClaimToken());

        EmailDeliveryJob untouched = jobRepository.findById(freshJob.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.PROCESSING, untouched.getStatus());
        assertEquals("live-worker", untouched.getClaimToken());
    }

    @Test
    void duplicateEnqueueAttemptsAreDatabaseDeduplicated() throws Exception {
        UUID orgId = UUID.randomUUID();
        String dedupKey = "duplicate-" + UUID.randomUUID();

        EmailDeliveryJob first = emailDeliveryService.enqueueEmail(
            orgId, UUID.randomUUID(), "first@example.test",
            "TEST", "Subject", "<p>Hi</p>", "Hi", dedupKey);
        assertNotNull(first);
        assertNull(emailDeliveryService.enqueueEmail(
            orgId, UUID.randomUUID(), "second@example.test",
            "TEST", "Subject", "<p>Hi</p>", "Hi", dedupKey));

        UUID concurrentOrgId = UUID.randomUUID();
        String concurrentKey = "concurrent-" + UUID.randomUUID();
        List<Callable<EmailDeliveryJob>> attempts = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            int index = i;
            attempts.add(() -> emailDeliveryService.enqueueEmail(
                concurrentOrgId, UUID.randomUUID(), "user" + index + "@example.test",
                "TEST", "Subject", "<p>Hi</p>", "Hi", concurrentKey));
        }

        List<EmailDeliveryJob> results = runAllConcurrently(attempts);
        assertEquals(1, results.stream().filter(Objects::nonNull).count());
        assertEquals(2, jobRepository.count());
    }

    @Test
    void sameDedupKeyIsAllowedAcrossOrganizations() {
        String dedupKey = "shared-" + UUID.randomUUID();
        UUID orgA = UUID.randomUUID();
        UUID orgB = UUID.randomUUID();

        EmailDeliveryJob first = emailDeliveryService.enqueueEmail(
            orgA, UUID.randomUUID(), "a@example.test",
            "TEST", "Subject", "<p>Hi</p>", "Hi", dedupKey);
        EmailDeliveryJob second = emailDeliveryService.enqueueEmail(
            orgB, UUID.randomUUID(), "b@example.test",
            "TEST", "Subject", "<p>Hi</p>", "Hi", dedupKey);

        assertNotNull(first);
        assertNotNull(second);
        assertFalse(first.getId().equals(second.getId()));
        assertEquals(2, jobRepository.count());
    }

    @Test
    @Transactional
    void enqueueEmailKeepsCallerPersistenceContextIntact() {
        UUID orgId = UUID.randomUUID();
        Instant now = Instant.now();
        EmailDeliveryJob managed = new EmailDeliveryJob();
        managed.setOrganizationId(orgId);
        managed.setRecipientEmail("probe@example.test");
        managed.setTemplateName("PROBE");
        managed.setSubject("Probe");
        managed.setBodyHtml("<p>Probe</p>");
        managed.setBodyText("Probe");
        managed.setStatus(EmailDeliveryStatus.PENDING);
        managed.setMaxRetries(3);
        managed.setCreatedAt(now);
        managed.setUpdatedAt(now);
        jobRepository.saveAndFlush(managed);
        assertTrue(entityManager.contains(managed));

        EmailDeliveryJob enqueued = emailDeliveryService.enqueueEmail(
            orgId, UUID.randomUUID(), "recipient@example.test",
            "TEST", "Subject", "<p>Hi</p>", "Hi", "context-" + UUID.randomUUID());

        assertNotNull(enqueued);
        assertTrue(entityManager.contains(managed),
            "enqueueEmail must not clear the caller's persistence context");
    }

    @Test
    void staleRecoveryIncrementsRetryCountAndSchedulesRetry() {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob job = enqueue(orgId, "stale-increment");
        EmailDeliveryJob stale = jobRepository.findById(job.getId()).orElseThrow();
        stale.setStatus(EmailDeliveryStatus.PROCESSING);
        stale.setClaimToken("dead-worker");
        stale.setProcessingStartedAt(Instant.now().minusSeconds(600));
        stale.setRetryCount(0);
        stale.setMaxRetries(3);
        jobRepository.saveAndFlush(stale);

        int recovered = jobStore.recoverStaleJobs();

        assertEquals(1, recovered);
        EmailDeliveryJob updated = jobRepository.findById(job.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.RETRYING, updated.getStatus());
        assertEquals(1, updated.getRetryCount());
        assertNull(updated.getClaimToken());
        assertNull(updated.getProcessingStartedAt());
        assertNotNull(updated.getNextRetryAt());
        assertTrue(updated.getLastError().contains("Recovered stale PROCESSING claim"));
    }

    @Test
    void staleRecoveryFailsPermanentlyAtMaxRetries() {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob job = enqueue(orgId, "stale-max");
        EmailDeliveryJob stale = jobRepository.findById(job.getId()).orElseThrow();
        stale.setStatus(EmailDeliveryStatus.PROCESSING);
        stale.setClaimToken("dead-worker");
        stale.setProcessingStartedAt(Instant.now().minusSeconds(600));
        stale.setRetryCount(2);
        stale.setMaxRetries(3);
        jobRepository.saveAndFlush(stale);

        int recovered = jobStore.recoverStaleJobs();

        assertEquals(1, recovered);
        EmailDeliveryJob updated = jobRepository.findById(job.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.FAILED, updated.getStatus());
        assertEquals(3, updated.getRetryCount());
        assertNull(updated.getNextRetryAt());
        assertNull(updated.getClaimToken());
        assertNull(updated.getProcessingStartedAt());
    }

    @Test
    void concurrentStaleRecoveryIncrementsSameClaimOnlyOnce() throws Exception {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob job = enqueue(orgId, "stale-race");
        EmailDeliveryJob stale = jobRepository.findById(job.getId()).orElseThrow();
        stale.setStatus(EmailDeliveryStatus.PROCESSING);
        stale.setClaimToken("dead-worker");
        stale.setProcessingStartedAt(Instant.now().minusSeconds(600));
        stale.setRetryCount(0);
        stale.setMaxRetries(5);
        jobRepository.saveAndFlush(stale);

        List<Integer> results = runAllConcurrently(List.of(
            () -> jobStore.recoverStaleJobs(),
            () -> jobStore.recoverStaleJobs()
        ));

        assertEquals(1, results.stream().mapToInt(Integer::intValue).sum());
        EmailDeliveryJob updated = jobRepository.findById(job.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.RETRYING, updated.getStatus());
        assertEquals(1, updated.getRetryCount());
    }

    @Test
    void staleRecoveryDoesNotTouchFreshProcessingClaim() {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob job = enqueue(orgId, "fresh-claim");
        EmailDeliveryJob fresh = jobRepository.findById(job.getId()).orElseThrow();
        fresh.setStatus(EmailDeliveryStatus.PROCESSING);
        fresh.setClaimToken("live-worker");
        fresh.setProcessingStartedAt(Instant.now());
        fresh.setRetryCount(1);
        fresh.setMaxRetries(3);
        jobRepository.saveAndFlush(fresh);

        int recovered = jobStore.recoverStaleJobs();

        assertEquals(0, recovered);
        EmailDeliveryJob unchanged = jobRepository.findById(job.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.PROCESSING, unchanged.getStatus());
        assertEquals("live-worker", unchanged.getClaimToken());
        assertEquals(1, unchanged.getRetryCount());
        assertNotNull(unchanged.getProcessingStartedAt());
    }

    @Test
    void staleRecoveryRecoversMissingClaimTokenWithoutInfiniteSelection() {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob job = enqueue(orgId, "stale-null-claim");
        EmailDeliveryJob stale = jobRepository.findById(job.getId()).orElseThrow();
        stale.setStatus(EmailDeliveryStatus.PROCESSING);
        stale.setClaimToken(null);
        stale.setProcessingStartedAt(Instant.now().minusSeconds(600));
        stale.setRetryCount(0);
        stale.setMaxRetries(3);
        jobRepository.saveAndFlush(stale);

        int recovered = jobStore.recoverStaleJobs();

        assertEquals(1, recovered);
        EmailDeliveryJob updated = jobRepository.findById(job.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.RETRYING, updated.getStatus());
        assertEquals(1, updated.getRetryCount());
        assertNull(updated.getClaimToken());
        assertNull(updated.getProcessingStartedAt());
        assertNotNull(updated.getNextRetryAt());
        assertTrue(updated.getLastError().contains("Recovered stale PROCESSING claim"));

        assertEquals(0, jobStore.recoverStaleJobs());
        EmailDeliveryJob afterSecondPass = jobRepository.findById(job.getId()).orElseThrow();
        assertEquals(EmailDeliveryStatus.RETRYING, afterSecondPass.getStatus());
        assertEquals(1, afterSecondPass.getRetryCount());
    }

    @Test
    void staleRecoveryUsesNonZeroRetryDelayForNextRetryAt() {
        UUID orgId = UUID.randomUUID();
        EmailDeliveryJob job = enqueue(orgId, "stale-delay");
        EmailDeliveryJob stale = jobRepository.findById(job.getId()).orElseThrow();
        stale.setStatus(EmailDeliveryStatus.PROCESSING);
        stale.setClaimToken("dead-worker");
        stale.setProcessingStartedAt(Instant.now().minusSeconds(600));
        stale.setRetryCount(1);
        stale.setMaxRetries(5);
        jobRepository.saveAndFlush(stale);

        long originalDelay = mailProperties.getRetryDelaySeconds();
        mailProperties.setRetryDelaySeconds(30);
        try {
            Instant before = Instant.now();
            int recovered = jobStore.recoverStaleJobs();
            Instant after = Instant.now();

            assertEquals(1, recovered);
            EmailDeliveryJob updated = jobRepository.findById(job.getId()).orElseThrow();
            assertEquals(EmailDeliveryStatus.RETRYING, updated.getStatus());
            assertEquals(2, updated.getRetryCount()); // nextRetryCount = 1 + 1
            assertNotNull(updated.getNextRetryAt());
            long delaySeconds = java.time.Duration.between(before, updated.getNextRetryAt()).getSeconds();
            // expected base*nextRetryCount = 30*2 = 60s; allow small clock window
            assertTrue(delaySeconds >= 59 && delaySeconds <= 61 + java.time.Duration.between(before, after).getSeconds());
        } finally {
            mailProperties.setRetryDelaySeconds(originalDelay);
        }
    }

    private EmailDeliveryJob enqueue(UUID orgId, String dedupKey) {
        EmailDeliveryJob job = emailDeliveryService.enqueueEmail(
            orgId,
            UUID.randomUUID(),
            "recipient-" + UUID.randomUUID() + "@example.test",
            "TEST",
            "Subject",
            "<p>Hi</p>",
            "Hi",
            dedupKey
        );
        assertNotNull(job);
        return job;
    }

    private <T> List<T> runAllConcurrently(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        try {
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    if (!start.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Concurrent test start timed out");
                    }
                    return task.call();
                }));
            }
            if (!ready.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent test workers did not become ready");
            }
            start.countDown();

            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(20, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
