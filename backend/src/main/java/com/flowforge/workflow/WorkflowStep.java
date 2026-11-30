package com.flowforge.workflow;

import com.flowforge.common.entity.BaseEntity;
import com.flowforge.user.Role;
import com.flowforge.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(
    name = "workflow_steps",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_workflow_steps_version_key", columnNames = {"workflow_version_id", "step_key"})
    }
)
public class WorkflowStep extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_version_id", nullable = false)
    private WorkflowVersion workflowVersion;

    @Column(name = "step_key", nullable = false, length = 80)
    private String stepKey;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "step_type", nullable = false, length = 30)
    private StepType stepType;

    @Column(name = "step_order", nullable = false)
    private int stepOrder;

    @Enumerated(EnumType.STRING)
    @Column(name = "assignee_type", length = 30)
    private AssigneeType assigneeType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assignee_role_id")
    private Role assigneeRole;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assignee_user_id")
    private User assigneeUser;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_policy", length = 30)
    private ApprovalPolicy approvalPolicy;

    @Column(name = "approval_deadline_hours")
    private Integer approvalDeadlineHours;

    @Column(name = "required", nullable = false)
    private boolean required = true;

    @Column(name = "allow_reassignment", nullable = false)
    private boolean allowReassignment = true;

    @Column(name = "config_json", columnDefinition = "TEXT")
    private String configJson;

    @Column(name = "pos_x", nullable = false)
    private int posX;

    @Column(name = "pos_y", nullable = false)
    private int posY;
}
