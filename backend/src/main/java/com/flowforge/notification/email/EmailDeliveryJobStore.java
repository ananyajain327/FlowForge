package com.flowforge.notification.email;

import com.flowforge.notification.EmailDeliveryStatus;
import com.flowforge.notification.entity.EmailDeliveryJob;
import com.flowforge.notification.repository.EmailDeliveryJobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class EmailDeliveryJobStore {

    private final EmailDeliveryJobRepository jobRepository;
    private final MailProperties mailProperties;
    private final Clock clock;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int recoverStaleJobs() {
        Instant now = Instant.now(clock);
        Instant cutoff = now.minusSeconds(Math.max(0L, mailProperties.getProcessingTimeoutSeconds()));
        int batchSize = Math.max(1, mailProperties.getClaimBatchSize());
        List<EmailDeliveryJob> staleJobs = jobRepository.findStaleJobsForRecovery(cutoff, batchSize);
        int recovered = 0;
        int skipped = 0;
        for (EmailDeliveryJob staleJob : staleJobs) {
            if (staleJob.getProcessingStartedAt() == null) {
                // Defensive: query filters null startedAt, but avoid a null-equality guard miss leaving a stuck row.
                log.warn("Skipped stale email recovery for job id={} because processingStartedAt is null.", staleJob.getId());
                skipped++;
                continue;
            }
            boolean missingClaimToken = staleJob.getClaimToken() == null || staleJob.getClaimToken().isBlank();
            if (missingClaimToken) {
                // Legacy/inconsistent state: still recover using null-safe guard; do not leave stuck.
                log.warn("Recovering stale email delivery job id={} with missing claim token.", staleJob.getId());
            }
            int nextRetryCount = staleJob.getRetryCount() + 1;
            int maxRetries = Math.max(1, staleJob.getMaxRetries());
            boolean permanent = nextRetryCount >= maxRetries;
            EmailDeliveryStatus status = permanent ? EmailDeliveryStatus.FAILED : EmailDeliveryStatus.RETRYING;
            Instant nextRetryAt = permanent ? null : nextRetryAt(nextRetryCount, now);
            int updated = jobRepository.recoverStaleJob(
                staleJob.getId(),
                staleJob.getClaimToken(),
                staleJob.getProcessingStartedAt(),
                staleJob.getRetryCount(),
                nextRetryCount,
                status,
                "Recovered stale PROCESSING claim",
                nextRetryAt,
                cutoff,
                now
            );
            if (updated == 1) {
                recovered += 1;
            } else {
                // Expected for concurrent claim/finalization/CAS mismatch; keep bounded summary only.
                skipped++;
            }
        }
        if (recovered > 0) {
            log.warn("Recovered {} stale email delivery job(s) for retry.", recovered);
        }
        if (skipped > 0) {
            log.info("Skipped {} stale email delivery candidate(s) during recovery (CAS mismatch or invalid state).", skipped);
        }
        return recovered;
    }

    private Instant nextRetryAt(int nextRetryCount, Instant now) {
        long base = Math.max(0L, mailProperties.getRetryDelaySeconds());
        if (base == 0L) {
            return now;
        }
        return now.plusSeconds(base * nextRetryCount);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<EmailDeliveryJob> claimDueJobs(String claimToken) {
        Instant now = Instant.now(clock);
        Instant claimableAt = now.plusSeconds(1);
        int batchSize = Math.max(1, mailProperties.getClaimBatchSize());
        List<String> dueIds = jobRepository.findDueJobIdsForClaim(claimableAt, batchSize);
        if (dueIds.isEmpty()) {
            return List.of();
        }

        List<UUID> ids = dueIds.stream().map(UUID::fromString).toList();
        int claimed = jobRepository.markClaimed(ids, claimToken, now);
        if (claimed != ids.size()) {
            log.warn("Claimed {} of {} due email delivery job(s); locked rows changed concurrently.",
                claimed, ids.size());
        }
        return jobRepository.findByClaimTokenOrderByCreatedAtAsc(claimToken);
    }

    @Transactional
    public Optional<EmailDeliveryJob> claimForRetry(UUID id, UUID organizationId, String claimToken) {
        Instant now = Instant.now(clock);
        int claimed = jobRepository.claimForRetry(id, organizationId, claimToken, now);
        if (claimed == 0) {
            return Optional.empty();
        }
        return jobRepository.findByIdAndOrganizationId(id, organizationId);
    }

    @Transactional
    public Optional<EmailDeliveryJob> requeueForRetry(UUID id, UUID organizationId) {
        Instant now = Instant.now(clock);
        jobRepository.requeueForRetry(id, organizationId, now);
        return jobRepository.findByIdAndOrganizationId(id, organizationId);
    }

    @Transactional
    public boolean markSent(UUID id, String claimToken, Instant sentAt) {
        return jobRepository.markSent(id, claimToken, sentAt) == 1;
    }

    @Transactional
    public boolean markFailure(
        UUID id,
        String claimToken,
        int retryCount,
        EmailDeliveryStatus status,
        String lastError,
        Instant nextRetryAt
    ) {
        Instant now = Instant.now(clock);
        return jobRepository.markFailure(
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
