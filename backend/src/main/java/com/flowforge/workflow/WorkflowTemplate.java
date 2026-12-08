package com.flowforge.workflow;

import com.flowforge.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(
    name = "workflow_templates",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_workflow_templates_code", columnNames = {"code"})
    }
)
public class WorkflowTemplate extends BaseEntity {

    @Column(name = "organization_id", columnDefinition = "CHAR(36)")
    private UUID organizationId;

    @Column(name = "created_by_user_id", columnDefinition = "CHAR(36)")
    private UUID createdByUserId;

    @Column(name = "is_public", nullable = false)
    private boolean publicTemplate = true;

    @Column(name = "tags", length = 500)
    private String tags;

    @Column(name = "code", nullable = false, unique = true, length = 80)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "description", nullable = false, length = 500)
    private String description;

    @Column(name = "category", nullable = false, length = 80)
    private String category;

    @Column(name = "step_count", nullable = false)
    private int stepCount;

    @Column(name = "definition_json", nullable = false, columnDefinition = "TEXT")
    private String definitionJson;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
