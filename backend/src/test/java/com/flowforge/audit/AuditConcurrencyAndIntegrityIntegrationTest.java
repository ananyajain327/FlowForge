package com.flowforge.audit;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.audit.entity.AuditLog;
import com.flowforge.audit.repository.AuditLogRepository;
import com.flowforge.audit.service.AuditService;
import com.flowforge.common.event.FlowForgeAuditEvent;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class AuditConcurrencyAndIntegrityIntegrationTest {

    @Autowired private AuditService auditService;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private PlatformTransactionManager txManager;

    @Test
    void concurrentSameOrganizationAuditsProduceUniqueOrderedHashChain() throws Exception {
        Organization org = newOrg("Audit Concurrency");
        int n = 8;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch ready = new CountDownLatch(n);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<AuditLog>> futures = new java.util.ArrayList<>();

        for (int i = 0; i < n; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("start latch timed out");
                }
                return auditService.record(FlowForgeAuditEvent.builder()
                    .organizationId(org.getId())
                    .action("CONCURRENT_AUDIT_" + idx)
                    .entityType("TEST")
                    .entityId("entity-" + idx)
                    .entityDisplay("Concurrent " + idx)
                    .outcome(AuditOutcome.SUCCESS)
                    .build());
            }));
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        for (Future<AuditLog> f : futures) {
            assertThat(f.get(20, TimeUnit.SECONDS)).isNotNull();
        }
        pool.shutdown();
        assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();

        List<AuditLog> entries = auditLogRepository.findByOrganizationIdOrderBySequenceNumberAsc(org.getId());
        assertThat(entries).hasSize(n);
        assertThat(entries.stream().map(AuditLog::getSequenceNumber).toList())
            .containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L);
        assertThat(entries.stream().map(AuditLog::getSequenceNumber).distinct().count()).isEqualTo(n);
        assertThat(auditService.verifyChain(org.getId()).valid()).isTrue();
    }

    @Test
    void auditRecordAfterSnapshotEstablishingReadUsesCurrentTail() throws Exception {
        Organization org = newOrg("Audit Snapshot");
        auditService.record(event(org.getId(), "SEED_1"));

        TransactionTemplate tt = new TransactionTemplate(txManager);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        CountDownLatch aReadDone = new CountDownLatch(1);
        CountDownLatch bCommitted = new CountDownLatch(1);

        Future<AuditLog> txA = pool.submit(() -> tt.execute(status -> {
            // Establish transaction snapshot / ordinary read before concurrent writer commits.
            auditLogRepository.countByOrganizationId(org.getId());
            aReadDone.countDown();
            try {
                if (!bCommitted.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("B did not commit");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            // Must use a current/locking latest-audit read after org-row lock, not stale snapshot tail.
            return auditService.record(event(org.getId(), "A_AFTER_B"));
        }));

        assertThat(aReadDone.await(10, TimeUnit.SECONDS)).isTrue();
        AuditLog b = auditService.record(event(org.getId(), "B_COMMITTED"));
        assertThat(b.getSequenceNumber()).isEqualTo(2L);
        bCommitted.countDown();

        AuditLog a = txA.get(20, TimeUnit.SECONDS);
        pool.shutdown();
        assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();

        List<AuditLog> entries = auditLogRepository.findByOrganizationIdOrderBySequenceNumberAsc(org.getId());
        assertThat(entries.stream().map(AuditLog::getSequenceNumber).toList()).containsExactly(1L, 2L, 3L);
        assertThat(entries.stream().map(AuditLog::getAction).toList()).containsExactly("SEED_1", "B_COMMITTED", "A_AFTER_B");
        assertThat(a.getSequenceNumber()).isEqualTo(3L);
        assertThat(auditService.verifyChain(org.getId()).valid()).isTrue();
    }

    @Test
    void auditSequencesAreIsolatedPerOrganization() {
        Organization orgA = newOrg("Audit A");
        Organization orgB = newOrg("Audit B");

        auditService.record(event(orgA.getId(), "A1"));
        auditService.record(event(orgB.getId(), "B1"));
        auditService.record(event(orgA.getId(), "A2"));

        List<AuditLog> a = auditLogRepository.findByOrganizationIdOrderBySequenceNumberAsc(orgA.getId());
        List<AuditLog> b = auditLogRepository.findByOrganizationIdOrderBySequenceNumberAsc(orgB.getId());

        assertThat(a.stream().map(AuditLog::getSequenceNumber).toList()).containsExactly(1L, 2L);
        assertThat(b.stream().map(AuditLog::getSequenceNumber).toList()).containsExactly(1L);
        assertThat(auditService.verifyChain(orgA.getId()).valid()).isTrue();
        assertThat(auditService.verifyChain(orgB.getId()).valid()).isTrue();
    }

    private FlowForgeAuditEvent event(UUID orgId, String action) {
        return FlowForgeAuditEvent.builder()
            .organizationId(orgId)
            .action(action)
            .entityType("TEST")
            .entityId(UUID.randomUUID().toString())
            .entityDisplay(action)
            .outcome(AuditOutcome.SUCCESS)
            .build();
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
