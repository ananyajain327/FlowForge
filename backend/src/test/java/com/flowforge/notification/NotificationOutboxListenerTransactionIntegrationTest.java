package com.flowforge.notification;

import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.notification.repository.NotificationOutboxEventRepository;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class NotificationOutboxListenerTransactionIntegrationTest {

    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private PlatformTransactionManager txManager;

    @MockBean private NotificationOutboxEventRepository outboxRepository;

    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(txManager);
    }

    @Test
    void enqueueFailurePropagatesAndRollsBackBusinessTransaction() {
        when(outboxRepository.insertIfAbsent(
            any(), any(), any(), any(), any(), anyInt(), any(), any(), any(), anyInt(), any()
        )).thenThrow(new RuntimeException("simulated outbox insert failure"));

        String slug = "outbox-fail-" + UUID.randomUUID().toString().substring(0, 8);
        UUID orgId = UUID.randomUUID();

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            Organization org = new Organization();
            org.setName("Outbox Fail Org");
            org.setSlug(slug);
            org.setStatus(OrganizationStatus.ACTIVE);
            org.setCreatedAt(Instant.now());
            org.setUpdatedAt(Instant.now());
            organizationRepository.save(org);

            eventPublisher.publishEvent(FlowForgeNotificationEvent.builder()
                .organizationId(orgId)
                .recipientUserId(UUID.randomUUID())
                .type(NotificationType.SYSTEM_ALERT)
                .title("t")
                .message("m")
                .dedupKey("outbox-fail-" + UUID.randomUUID())
                .build());
        })).isInstanceOf(RuntimeException.class)
          .hasMessageContaining("simulated outbox insert failure");

        assertThat(organizationRepository.findBySlugIgnoreCase(slug)).isEmpty();
    }
}
