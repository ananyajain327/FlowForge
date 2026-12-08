package com.flowforge.notification.service;

import com.flowforge.notification.NotificationOutboxProperties;
import com.flowforge.notification.NotificationOutboxRetryPolicy;
import com.flowforge.notification.NotificationOutboxStatus;
import com.flowforge.notification.entity.NotificationOutboxEvent;
import com.flowforge.notification.repository.NotificationOutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationOutboxWorkerStore {

    private final NotificationOutboxEventRepository outboxRepository;
    private final NotificationOutboxProperties properties;
    private final NotificationOutboxRetryPolicy retryPolicy;
    private final Clock clock;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int recoverStaleEvents() {
        Instant now = Instant.now(clock);
        Instant cutoff = now.minusSeconds(Math.max(0L, properties.getProcessingTimeoutSeconds()));
        int batchSize = Math.max(1, properties.getClaimBatchSize());
        List<NotificationOutboxEvent> staleEvents = outboxRepository.findStaleEventsForRecovery(cutoff, batchSize);
        int recovered = 0;
        for (NotificationOutboxEvent staleEvent : staleEvents) {
            int nextRetryCount = staleEvent.getRetryCount() + 1;
            int maxRetries = Math.max(1, staleEvent.getMaxRetries());
            boolean permanent = retryPolicy.isPermanent(nextRetryCount, maxRetries);
            NotificationOutboxStatus status = permanent
                ? NotificationOutboxStatus.FAILED
                : NotificationOutboxStatus.RETRYING;
            Instant nextRetryAt = permanent ? null : retryPolicy.nextRetryAt(nextRetryCount, now);
            int updated = outboxRepository.recoverStaleEvent(
                staleEvent.getId(),
                staleEvent.getClaimToken(),
                staleEvent.getProcessingStartedAt(),
                staleEvent.getRetryCount(),
                nextRetryCount,
                status,
                "Recovered stale PROCESSING claim",
                nextRetryAt,
                cutoff,
                now
            );
            recovered += updated;
        }
        if (recovered > 0) {
            log.warn("Recovered {} stale notification outbox event(s) for retry.", recovered);
        }
        return recovered;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<NotificationOutboxEvent> claimDueEvents(String claimToken) {
        Instant now = Instant.now(clock);
        Instant claimableAt = now.plusSeconds(1);
        int batchSize = Math.max(1, properties.getClaimBatchSize());
        List<String> dueIds = outboxRepository.findDueEventIdsForClaim(claimableAt, batchSize);
        if (dueIds.isEmpty()) {
            return List.of();
        }

        List<UUID> ids = dueIds.stream().map(UUID::fromString).toList();
        int claimed = outboxRepository.markClaimed(ids, claimToken, now);
        if (claimed != ids.size()) {
            log.warn("Claimed {} of {} due notification outbox event(s); locked rows changed concurrently.",
                claimed, ids.size());
        }
        return outboxRepository.findByClaimTokenOrderByCreatedAtAsc(claimToken);
    }

    @Transactional
    public boolean markProcessed(UUID id, String claimToken, Instant processedAt) {
        return outboxRepository.markProcessed(id, claimToken, processedAt) == 1;
    }

    @Transactional
    public boolean markFailure(
        UUID id,
        String claimToken,
        int retryCount,
        NotificationOutboxStatus status,
        String lastError,
        Instant nextRetryAt
    ) {
        Instant now = Instant.now(clock);
        return outboxRepository.markFailure(
            id,
            claimToken,
            retryCount,
            status,
            lastError,
            nextRetryAt,
            now
        ) == 1;
    }
}
