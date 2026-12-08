package com.flowforge.audit;

import com.flowforge.audit.repository.AuditLogRepository;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
@ActiveProfiles("test")
class AuditFailureRollbackIntegrationTest {

    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private com.flowforge.audit.service.AuditService auditService;
    @Autowired private PlatformTransactionManager txManager;

    @SpyBean
    private AuditLogRepository auditLogRepositorySpy;

    @Test
    void auditPersistenceFailureMarksBusinessTransactionRollbackOnly() {
        Organization org = newOrg("Audit Fail");
        Organization probe = newOrg("Audit Probe");
        UUID probeId = probe.getId();

        doThrow(new RuntimeException("simulated audit persistence failure"))
            .when(auditLogRepositorySpy).save(any());

        TransactionTemplate tt = new TransactionTemplate(txManager);
        AtomicReference<Throwable> failure = new AtomicReference<>();

        assertThatThrownBy(() -> tt.executeWithoutResult(status -> {
            Organization managed = organizationRepository.findById(probeId).orElseThrow();
            managed.setDescription("changed-in-business-tx");
            organizationRepository.saveAndFlush(managed);

            try {
                auditService.record(FlowForgeAuditEvent.builder()
                    .organizationId(org.getId())
                    .action("SHOULD_FAIL")
                    .entityType("TEST")
                    .entityId("x")
                    .entityDisplay("x")
                    .outcome(com.flowforge.audit.AuditOutcome.SUCCESS)
                    .build());
            } catch (Throwable t) {
                failure.set(t);
                throw t;
            }
        })).isInstanceOf(RuntimeException.class);

        assertThat(failure.get()).isInstanceOf(RuntimeException.class)
            .hasMessageContaining("simulated audit persistence failure");

        Organization reloaded = organizationRepository.findById(probeId).orElseThrow();
        assertThat(reloaded.getDescription()).isNull();
        assertThat(auditLogRepository.findByOrganizationIdOrderBySequenceNumberAsc(org.getId())).isEmpty();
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
