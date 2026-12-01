package com.flowforge.notification.entity;

import com.flowforge.notification.NotificationDeliveryStatus;
import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "id", nullable = false, updatable = false, length = 36)
    private UUID id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "organization_id", nullable = false, updatable = false, length = 36)
    private UUID organizationId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "recipient_user_id", nullable = false, updatable = false, length = 36)
    private UUID recipientUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "notification_type", nullable = false, length = 50)
    private NotificationType notificationType;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "message", nullable = false, length = 1000)
    private String message;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "related_request_id", length = 36)
    private UUID relatedRequestId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "related_task_id", length = 36)
    private UUID relatedTaskId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "related_workflow_id", length = 36)
    private UUID relatedWorkflowId;

    @Column(name = "action_url", length = 500)
    private String actionUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 20)
    private NotificationPriority priority = NotificationPriority.NORMAL;

    @Column(name = "is_read", nullable = false)
    private boolean read = false;

    @Column(name = "read_at")
    private Instant readAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_status", nullable = false, length = 30)
    private NotificationDeliveryStatus deliveryStatus = NotificationDeliveryStatus.DELIVERED;

    @Column(name = "dedup_key", length = 160)
    private String dedupKey;

    @Column(name = "metadata_summary", length = 500)
    private String metadataSummary;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.priority == null) {
            this.priority = NotificationPriority.NORMAL;
        }
        if (this.deliveryStatus == null) {
            this.deliveryStatus = NotificationDeliveryStatus.DELIVERED;
        }
    }
}
