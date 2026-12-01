package com.flowforge.notification.entity;

import com.flowforge.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "notification_preferences")
public class NotificationPreference extends BaseEntity {

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "organization_id", nullable = false, length = 36)
    private UUID organizationId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "user_id", nullable = false, length = 36)
    private UUID userId;

    @Column(name = "in_app_enabled", nullable = false)
    private boolean inAppEnabled = true;

    @Column(name = "email_enabled", nullable = false)
    private boolean emailEnabled = true;

    @Column(name = "task_assignment_enabled", nullable = false)
    private boolean taskAssignmentEnabled = true;

    @Column(name = "approval_enabled", nullable = false)
    private boolean approvalEnabled = true;

    @Column(name = "request_status_enabled", nullable = false)
    private boolean requestStatusEnabled = true;

    @Column(name = "sla_warning_enabled", nullable = false)
    private boolean slaWarningEnabled = true;

    @Column(name = "escalation_enabled", nullable = false)
    private boolean escalationEnabled = true;

    @Column(name = "workflow_update_enabled", nullable = false)
    private boolean workflowUpdateEnabled = true;
}
