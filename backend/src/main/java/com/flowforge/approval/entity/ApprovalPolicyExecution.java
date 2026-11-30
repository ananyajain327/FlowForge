package com.flowforge.approval.entity;

import com.flowforge.approval.PolicyExecutionStatus;
import com.flowforge.workflow.ApprovalPolicy;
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
    name = "approval_policy_executions",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uq_ape_inst_step_round",
            columnNames = {"workflow_instance_id", "workflow_step_id", "round_number"}
        )
    }
)
public class ApprovalPolicyExecution {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "id", nullable = false, updatable = false, length = 36)
    private UUID id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "organization_id", nullable = false, length = 36)
    private UUID organizationId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_instance_id", nullable = false)
    private WorkflowInstance workflowInstance;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_step_id", nullable = false)
    private WorkflowStep workflowStep;

    @Column(name = "round_number", nullable = false)
    private int roundNumber = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "policy", nullable = false, length = 30)
    private ApprovalPolicy policy;

    @Column(name = "required_count", nullable = false)
    private int requiredCount = 1;

    @Column(name = "approved_count", nullable = false)
    private int approvedCount;

    @Column(name = "rejected_count", nullable = false)
    private int rejectedCount;

    @Column(name = "current_sequence_index", nullable = false)
    private int currentSequenceIndex;

    @Column(name = "approver_ids_json", columnDefinition = "TEXT")
    private String approverIdsJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private PolicyExecutionStatus status = PolicyExecutionStatus.PENDING;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;
}
