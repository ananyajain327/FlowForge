package com.flowforge.request.entity;

import com.flowforge.common.entity.BaseEntity;
import com.flowforge.department.Department;
import com.flowforge.request.RequestStatus;
import com.flowforge.user.User;
import com.flowforge.workflow.Workflow;
import com.flowforge.workflow.WorkflowVersion;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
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
@Table(
    name = "requests",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_requests_org_number", columnNames = {"organization_id", "request_number"}),
        @UniqueConstraint(name = "uq_requests_instance_id", columnNames = {"workflow_instance_id"}),
        @UniqueConstraint(name = "uq_requests_org_idempotency", columnNames = {"organization_id", "idempotency_key"})
    }
)
public class ServiceRequest extends BaseEntity {

    @Column(name = "request_number", nullable = false, length = 40)
    private String requestNumber;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "organization_id", nullable = false, length = 36)
    private UUID organizationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department department;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_id", nullable = false)
    private Workflow workflow;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workflow_version_id")
    private WorkflowVersion workflowVersion;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workflow_instance_id")
    private WorkflowInstance workflowInstance;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requester_user_id", nullable = false)
    private User requester;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "description", length = 1000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private RequestStatus status = RequestStatus.DRAFT;

    @Column(name = "draft_form_data_json", columnDefinition = "TEXT")
    private String draftFormDataJson;

    @Column(name = "idempotency_key", length = 100)
    private String idempotencyKey;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;
}
