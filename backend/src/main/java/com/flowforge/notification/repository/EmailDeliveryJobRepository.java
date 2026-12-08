package com.flowforge.notification.repository;

import com.flowforge.notification.EmailDeliveryStatus;
import com.flowforge.notification.entity.EmailDeliveryJob;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmailDeliveryJobRepository extends JpaRepository<EmailDeliveryJob, UUID> {

    Optional<EmailDeliveryJob> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<EmailDeliveryJob> findByClaimTokenOrderByCreatedAtAsc(String claimToken);

    long countByOrganizationIdAndStatus(UUID organizationId, EmailDeliveryStatus status);

    Page<EmailDeliveryJob> findByOrganizationIdAndStatusOrderByCreatedAtDesc(
        UUID organizationId,
        EmailDeliveryStatus status,
        Pageable pageable
    );

    @Query(value = """
        SELECT id FROM email_delivery_jobs
        WHERE status = 'PENDING'
           OR (status = 'RETRYING' AND (next_retry_at IS NULL OR next_retry_at <= :now))
        ORDER BY created_at ASC, id ASC
        LIMIT :limit
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<String> findDueJobIdsForClaim(@Param("now") Instant now, @Param("limit") int limit);

    @Query(value = """
        SELECT * FROM email_delivery_jobs
        WHERE status = 'PROCESSING'
          AND processing_started_at IS NOT NULL
          AND processing_started_at < :cutoff
        ORDER BY processing_started_at ASC, id ASC
        LIMIT :limit
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<EmailDeliveryJob> findStaleJobsForRecovery(
        @Param("cutoff") Instant cutoff,
        @Param("limit") int limit
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE EmailDeliveryJob e
        SET e.status = :status,
            e.retryCount = :retryCount,
            e.lastError = :reason,
            e.nextRetryAt = :nextRetryAt,
            e.claimToken = NULL,
            e.processingStartedAt = NULL,
            e.updatedAt = :now
        WHERE e.id = :id
          AND e.status = com.flowforge.notification.EmailDeliveryStatus.PROCESSING
          AND ((:claimToken IS NULL AND e.claimToken IS NULL) OR e.claimToken = :claimToken)
          AND e.processingStartedAt = :processingStartedAt
          AND e.processingStartedAt < :cutoff
          AND e.retryCount = :expectedRetryCount
        """)
    int recoverStaleJob(
        @Param("id") UUID id,
        @Param("claimToken") String claimToken,
        @Param("processingStartedAt") Instant processingStartedAt,
        @Param("expectedRetryCount") int expectedRetryCount,
        @Param("retryCount") int retryCount,
        @Param("status") EmailDeliveryStatus status,
        @Param("reason") String reason,
        @Param("nextRetryAt") Instant nextRetryAt,
        @Param("cutoff") Instant cutoff,
        @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE EmailDeliveryJob e
        SET e.status = com.flowforge.notification.EmailDeliveryStatus.PROCESSING,
            e.claimToken = :claimToken,
            e.processingStartedAt = :now,
            e.nextRetryAt = NULL,
            e.updatedAt = :now
        WHERE e.id IN :ids
          AND e.status IN (com.flowforge.notification.EmailDeliveryStatus.PENDING,
                           com.flowforge.notification.EmailDeliveryStatus.RETRYING)
        """)
    int markClaimed(
        @Param("ids") List<UUID> ids,
        @Param("claimToken") String claimToken,
        @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE EmailDeliveryJob e
        SET e.status = com.flowforge.notification.EmailDeliveryStatus.SENT,
            e.sentAt = :sentAt,
            e.lastError = NULL,
            e.nextRetryAt = NULL,
            e.claimToken = NULL,
            e.processingStartedAt = NULL,
            e.updatedAt = :sentAt
        WHERE e.id = :id
          AND e.status = com.flowforge.notification.EmailDeliveryStatus.PROCESSING
          AND e.claimToken = :claimToken
        """)
    int markSent(
        @Param("id") UUID id,
        @Param("claimToken") String claimToken,
        @Param("sentAt") Instant sentAt
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE EmailDeliveryJob e
        SET e.status = :status,
            e.retryCount = :retryCount,
            e.lastError = :lastError,
            e.nextRetryAt = :nextRetryAt,
            e.claimToken = NULL,
            e.processingStartedAt = NULL,
            e.updatedAt = :now
        WHERE e.id = :id
          AND e.status = com.flowforge.notification.EmailDeliveryStatus.PROCESSING
          AND e.claimToken = :claimToken
        """)
    int markFailure(
        @Param("id") UUID id,
        @Param("claimToken") String claimToken,
        @Param("retryCount") int retryCount,
        @Param("status") EmailDeliveryStatus status,
        @Param("lastError") String lastError,
        @Param("nextRetryAt") Instant nextRetryAt,
        @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE EmailDeliveryJob e
        SET e.status = com.flowforge.notification.EmailDeliveryStatus.PROCESSING,
            e.claimToken = :claimToken,
            e.processingStartedAt = :now,
            e.nextRetryAt = NULL,
            e.lastError = NULL,
            e.maxRetries = CASE WHEN e.retryCount >= e.maxRetries THEN e.retryCount + 1 ELSE e.maxRetries END,
            e.updatedAt = :now
        WHERE e.id = :id
          AND e.organizationId = :organizationId
          AND e.status IN (com.flowforge.notification.EmailDeliveryStatus.PENDING,
                           com.flowforge.notification.EmailDeliveryStatus.RETRYING,
                           com.flowforge.notification.EmailDeliveryStatus.FAILED)
        """)
    int claimForRetry(
        @Param("id") UUID id,
        @Param("organizationId") UUID organizationId,
        @Param("claimToken") String claimToken,
        @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE EmailDeliveryJob e
        SET e.status = com.flowforge.notification.EmailDeliveryStatus.RETRYING,
            e.nextRetryAt = :now,
            e.claimToken = NULL,
            e.processingStartedAt = NULL,
            e.maxRetries = CASE WHEN e.retryCount >= e.maxRetries THEN e.retryCount + 1 ELSE e.maxRetries END,
            e.updatedAt = :now
        WHERE e.id = :id
          AND e.organizationId = :organizationId
          AND e.status IN (com.flowforge.notification.EmailDeliveryStatus.PENDING,
                           com.flowforge.notification.EmailDeliveryStatus.RETRYING,
                           com.flowforge.notification.EmailDeliveryStatus.FAILED)
        """)
    int requeueForRetry(
        @Param("id") UUID id,
        @Param("organizationId") UUID organizationId,
        @Param("now") Instant now
    );

    @Modifying(flushAutomatically = true)
    @Query(value = """
        INSERT INTO email_delivery_jobs (
            id, organization_id, recipient_user_id, recipient_email, template_name,
            subject, body_html, body_text, status, retry_count, max_retries,
            next_retry_at, last_error, dedup_key, sent_at, created_at, updated_at
        ) VALUES (
            :id, :organizationId, :recipientUserId, :recipientEmail, :templateName,
            :subject, :bodyHtml, :bodyText, 'PENDING', 0, :maxRetries,
            NULL, NULL, :dedupKey, NULL, :now, :now
        )
        ON DUPLICATE KEY UPDATE id = id
        """, nativeQuery = true)
    int insertIfAbsent(
        @Param("id") String id,
        @Param("organizationId") String organizationId,
        @Param("recipientUserId") String recipientUserId,
        @Param("recipientEmail") String recipientEmail,
        @Param("templateName") String templateName,
        @Param("subject") String subject,
        @Param("bodyHtml") String bodyHtml,
        @Param("bodyText") String bodyText,
        @Param("maxRetries") int maxRetries,
        @Param("dedupKey") String dedupKey,
        @Param("now") Timestamp now
    );
}
