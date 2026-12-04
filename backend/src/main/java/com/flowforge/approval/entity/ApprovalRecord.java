package com.flowforge.approval.entity;

import com.flowforge.approval.ApprovalDecision;
import com.flowforge.request.entity.ServiceRequest;
import com.flowforge.task.entity.WorkflowTask;
import com.flowforge.user.User;
import com.flowforge.workflow.WorkflowStep;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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
@Table(name = "approvals")
public class ApprovalRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "id", nullable = false, updatable = false, length = 36)
    private UUID id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "organization_id", nullable = false, length = 36)
    private UUID organizationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "request_id")
    private ServiceRequest request;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_instance_id", nullable = false)
    private WorkflowInstance workflowInstance;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id", nullable = false)
    private WorkflowTask task;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_step_id", nullable = false)
    private WorkflowStep workflowStep;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "approver_user_id", nullable = false)
    private User approver;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, length = 30)
    private ApprovalDecision decision;

    @Column(name = "comments", length = 2000)
    private String comments;

    @Column(name = "reason", length = 1000)
    private String reason;

    @Column(name = "internal_only", nullable = false)
    private boolean internalOnly;

    /**
     * DB-level guard for F-05: TRUE for terminal decisions (APPROVED/REJECTED/SENT_BACK),
     * NULL for non-terminal records. Paired with UNIQUE(task_id, terminal_flag) so at most
     * one terminal decision can ever exist per task, even under concurrent transactions.
     */
    @Column(name = "terminal_flag")
    private Boolean terminalFlag;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "delegated_from_user_id")
    private User delegatedFrom;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "delegated_to_user_id")
    private User delegatedTo;

    @Column(name = "decided_at", nullable = false)
    private Instant decidedAt;
}
