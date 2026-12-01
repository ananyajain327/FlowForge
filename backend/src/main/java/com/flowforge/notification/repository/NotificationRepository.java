package com.flowforge.notification.repository;

import com.flowforge.notification.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository
    extends JpaRepository<Notification, UUID>, JpaSpecificationExecutor<Notification> {

    Optional<Notification> findByIdAndOrganizationIdAndRecipientUserId(
        UUID id,
        UUID organizationId,
        UUID recipientUserId
    );

    long countByOrganizationIdAndRecipientUserIdAndReadFalse(UUID organizationId, UUID recipientUserId);

    boolean existsByOrganizationIdAndRecipientUserIdAndDedupKey(
        UUID organizationId,
        UUID recipientUserId,
        String dedupKey
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE Notification n
        SET n.read = true, n.readAt = :readAt
        WHERE n.organizationId = :orgId
          AND n.recipientUserId = :userId
          AND n.read = false
        """)
    int markAllAsRead(
        @Param("orgId") UUID organizationId,
        @Param("userId") UUID recipientUserId,
        @Param("readAt") Instant readAt
    );
}
