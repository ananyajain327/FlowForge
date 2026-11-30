package com.flowforge.sla.entity;

import com.flowforge.common.entity.BaseEntity;
import com.flowforge.sla.SlaDurationUnit;
import com.flowforge.workflow.Workflow;
import com.flowforge.workflow.WorkflowStep;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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
@Table(name = "sla_policies")
public class SlaPolicy extends BaseEntity {

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "organization_id", nullable = false, length = 36)
    private UUID organizationId;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workflow_id")
    private Workflow workflow;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workflow_step_id")
    private WorkflowStep workflowStep;

    @Column(name = "duration_value", nullable = false)
    private int durationValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "duration_unit", nullable = false, length = 20)
    private SlaDurationUnit durationUnit = SlaDurationUnit.HOURS;

    @Column(name = "warning_threshold_percent", nullable = false)
    private int warningThresholdPercent = 75;

    @Column(name = "priority_durations_json", columnDefinition = "TEXT")
    private String priorityDurationsJson;

    @Column(name = "escalation_enabled", nullable = false)
    private boolean escalationEnabled = true;

    @Column(name = "max_escalation_level", nullable = false)
    private int maxEscalationLevel = 3;

    @Column(name = "active", nullable = false)
    private boolean active = true;
}
