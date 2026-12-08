package com.flowforge.notification.repository;

import com.flowforge.notification.NotificationOutboxStatus;
import com.flowforge.notification.entity.NotificationOutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface NotificationOutboxEventRepository extends JpaRepository<NotificationOutboxEvent, UUID> {
    boolean existsByOrganizationIdAndEventKey(UUID organizationId, String eventKey);

    List<NotificationOutboxEvent> findByClaimTokenOrderByCreatedAtAsc(String claimToken);

    @Query(value = """
        SELECT id FROM notification_outbox_events
        WHERE status = 'PENDING'
           OR (status = 'RETRYING' AND (next_retry_at IS NULL OR next_retry_at <= :now))
        ORDER BY created_at ASC, id ASC
        LIMIT :limit
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<String> findDueEventIdsForClaim(@Param("now") Instant now, @Param("limit") int limit);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE NotificationOutboxEvent e
        SET e.status = com.flowforge.notification.NotificationOutboxStatus.PROCESSING,
            e.claimToken = :claimToken,
            e.processingStartedAt = :now,
            e.nextRetryAt = NULL,
            e.updatedAt = :now
        WHERE e.id IN :ids
          AND e.status IN (com.flowforge.notification.NotificationOutboxStatus.PENDING,
                           com.flowforge.notification.NotificationOutboxStatus.RETRYING)
        """)
    int markClaimed(
        @Param("ids") List<UUID> ids,
        @Param("claimToken") String claimToken,
        @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE NotificationOutboxEvent e
        SET e.status = com.flowforge.notification.NotificationOutboxStatus.PROCESSED,
            e.processedAt = :processedAt,
            e.lastError = NULL,
            e.nextRetryAt = NULL,
            e.claimToken = NULL,
            e.processingStartedAt = NULL,
            e.updatedAt = :processedAt
        WHERE e.id = :id
          AND e.status = com.flowforge.notification.NotificationOutboxStatus.PROCESSING
          AND e.claimToken = :claimToken
        """)
    int markProcessed(
        @Param("id") UUID id,
        @Param("claimToken") String claimToken,
        @Param("processedAt") Instant processedAt
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE NotificationOutboxEvent e
        SET e.status = :status,
            e.retryCount = :retryCount,
            e.lastError = :lastError,
            e.nextRetryAt = :nextRetryAt,
            e.claimToken = NULL,
            e.processingStartedAt = NULL,
            e.updatedAt = :now
        WHERE e.id = :id
          AND e.status = com.flowforge.notification.NotificationOutboxStatus.PROCESSING
          AND e.claimToken = :claimToken
        """)
    int markFailure(
        @Param("id") UUID id,
        @Param("claimToken") String claimToken,
        @Param("retryCount") int retryCount,
        @Param("status") NotificationOutboxStatus status,
        @Param("lastError") String lastError,
        @Param("nextRetryAt") Instant nextRetryAt,
        @Param("now") Instant now
    );

    @Query(value = """
        SELECT * FROM notification_outbox_events
        WHERE status = 'PROCESSING'
          AND processing_started_at IS NOT NULL
          AND processing_started_at < :cutoff
        ORDER BY processing_started_at ASC, id ASC
        LIMIT :limit
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<NotificationOutboxEvent> findStaleEventsForRecovery(
        @Param("cutoff") Instant cutoff,
        @Param("limit") int limit
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE NotificationOutboxEvent e
        SET e.status = :status,
            e.retryCount = :retryCount,
            e.lastError = :reason,
            e.nextRetryAt = :nextRetryAt,
            e.claimToken = NULL,
            e.processingStartedAt = NULL,
            e.updatedAt = :now
        WHERE e.id = :id
          AND e.status = com.flowforge.notification.NotificationOutboxStatus.PROCESSING
          AND e.claimToken = :claimToken
          AND e.processingStartedAt = :processingStartedAt
          AND e.processingStartedAt < :cutoff
          AND e.retryCount = :expectedRetryCount
        """)
    int recoverStaleEvent(
        @Param("id") UUID id,
        @Param("claimToken") String claimToken,
        @Param("processingStartedAt") Instant processingStartedAt,
        @Param("expectedRetryCount") int expectedRetryCount,
        @Param("retryCount") int retryCount,
        @Param("status") NotificationOutboxStatus status,
        @Param("reason") String reason,
        @Param("nextRetryAt") Instant nextRetryAt,
        @Param("cutoff") Instant cutoff,
        @Param("now") Instant now
    );

    @Modifying(flushAutomatically = true)
    @Query(value = """
        INSERT INTO notification_outbox_events (
            id, organization_id, recipient_user_id, notification_type, event_type,
            payload_version, payload_json, event_key, dedup_key, status,
            retry_count, max_retries, next_retry_at, last_error,
            claim_token, processing_started_at, processed_at, created_at, updated_at
        ) VALUES (
            :id, :organizationId, :recipientUserId, :notificationType, :eventType,
            :payloadVersion, :payloadJson, :eventKey, :dedupKey, 'PENDING',
            0, :maxRetries, NULL, NULL,
            NULL, NULL, NULL, :now, :now
        )
        ON DUPLICATE KEY UPDATE id = id
        """, nativeQuery = true)
    int insertIfAbsent(
        @Param("id") String id,
        @Param("organizationId") String organizationId,
        @Param("recipientUserId") String recipientUserId,
        @Param("notificationType") String notificationType,
        @Param("eventType") String eventType,
        @Param("payloadVersion") int payloadVersion,
        @Param("payloadJson") String payloadJson,
        @Param("eventKey") String eventKey,
        @Param("dedupKey") String dedupKey,
        @Param("maxRetries") int maxRetries,
        @Param("now") Timestamp now
    );
}
