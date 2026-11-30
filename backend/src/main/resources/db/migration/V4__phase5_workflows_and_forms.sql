-- ============================================================================
-- FlowForge V4 Schema Migration (Phase 5: Visual Workflow Builder & Forms)
-- ============================================================================

CREATE TABLE workflows (
    id CHAR(36) NOT NULL,
    organization_id CHAR(36) NOT NULL,
    name VARCHAR(150) NOT NULL,
    code VARCHAR(80) NOT NULL,
    description VARCHAR(1000) NULL,
    category VARCHAR(80) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    current_version_number INT NOT NULL DEFAULT 1,
    published_version_number INT NULL,
    created_by_user_id CHAR(36) NOT NULL,
    updated_by_user_id CHAR(36) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_workflows PRIMARY KEY (id),
    CONSTRAINT uq_workflows_org_code UNIQUE (organization_id, code),
    CONSTRAINT fk_workflows_org FOREIGN KEY (organization_id)
        REFERENCES organizations (id) ON DELETE CASCADE,
    CONSTRAINT fk_workflows_created_by FOREIGN KEY (created_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_workflows_updated_by FOREIGN KEY (updated_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX idx_workflows_org_status ON workflows (organization_id, status);
CREATE INDEX idx_workflows_org_category ON workflows (organization_id, category);
CREATE INDEX idx_workflows_org_updated ON workflows (organization_id, updated_at);

CREATE TABLE workflow_versions (
    id CHAR(36) NOT NULL,
    workflow_id CHAR(36) NOT NULL,
    version_number INT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    sla_config_json TEXT NULL,
    published_by_user_id CHAR(36) NULL,
    published_at TIMESTAMP NULL,
    created_by_user_id CHAR(36) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_workflow_versions PRIMARY KEY (id),
    CONSTRAINT uq_workflow_versions_wf_num UNIQUE (workflow_id, version_number),
    CONSTRAINT fk_workflow_versions_wf FOREIGN KEY (workflow_id)
        REFERENCES workflows (id) ON DELETE CASCADE,
    CONSTRAINT fk_workflow_versions_published_by FOREIGN KEY (published_by_user_id)
        REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_workflow_versions_created_by FOREIGN KEY (created_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX idx_workflow_versions_wf_status ON workflow_versions (workflow_id, status);

CREATE TABLE workflow_steps (
    id CHAR(36) NOT NULL,
    workflow_version_id CHAR(36) NOT NULL,
    step_key VARCHAR(80) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(500) NULL,
    step_type VARCHAR(30) NOT NULL,
    step_order INT NOT NULL DEFAULT 0,
    assignee_type VARCHAR(30) NULL,
    assignee_role_id CHAR(36) NULL,
    assignee_user_id CHAR(36) NULL,
    approval_policy VARCHAR(30) NULL,
    approval_deadline_hours INT NULL,
    required BOOLEAN NOT NULL DEFAULT TRUE,
    allow_reassignment BOOLEAN NOT NULL DEFAULT TRUE,
    config_json TEXT NULL,
    pos_x INT NOT NULL DEFAULT 0,
    pos_y INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_workflow_steps PRIMARY KEY (id),
    CONSTRAINT uq_workflow_steps_version_key UNIQUE (workflow_version_id, step_key),
    CONSTRAINT fk_workflow_steps_version FOREIGN KEY (workflow_version_id)
        REFERENCES workflow_versions (id) ON DELETE CASCADE,
    CONSTRAINT fk_workflow_steps_role FOREIGN KEY (assignee_role_id)
        REFERENCES roles (id) ON DELETE SET NULL,
    CONSTRAINT fk_workflow_steps_user FOREIGN KEY (assignee_user_id)
        REFERENCES users (id) ON DELETE SET NULL
);

CREATE INDEX idx_workflow_steps_version_order ON workflow_steps (workflow_version_id, step_order);

CREATE TABLE workflow_transitions (
    id CHAR(36) NOT NULL,
    workflow_version_id CHAR(36) NOT NULL,
    from_step_id CHAR(36) NOT NULL,
    to_step_id CHAR(36) NOT NULL,
    label VARCHAR(120) NULL,
    route_type VARCHAR(30) NOT NULL DEFAULT 'NEXT',
    condition_group_json TEXT NULL,
    priority_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_workflow_transitions PRIMARY KEY (id),
    CONSTRAINT fk_workflow_transitions_version FOREIGN KEY (workflow_version_id)
        REFERENCES workflow_versions (id) ON DELETE CASCADE,
    CONSTRAINT fk_workflow_transitions_from FOREIGN KEY (from_step_id)
        REFERENCES workflow_steps (id) ON DELETE CASCADE,
    CONSTRAINT fk_workflow_transitions_to FOREIGN KEY (to_step_id)
        REFERENCES workflow_steps (id) ON DELETE CASCADE
);

CREATE INDEX idx_workflow_transitions_version_from ON workflow_transitions (workflow_version_id, from_step_id);

CREATE TABLE workflow_form_definitions (
    id CHAR(36) NOT NULL,
    workflow_version_id CHAR(36) NOT NULL,
    title VARCHAR(150) NOT NULL,
    description VARCHAR(500) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_workflow_form_definitions PRIMARY KEY (id),
    CONSTRAINT uq_workflow_form_definitions_version UNIQUE (workflow_version_id),
    CONSTRAINT fk_workflow_form_definitions_version FOREIGN KEY (workflow_version_id)
        REFERENCES workflow_versions (id) ON DELETE CASCADE
);

CREATE TABLE workflow_form_fields (
    id CHAR(36) NOT NULL,
    form_definition_id CHAR(36) NOT NULL,
    field_key VARCHAR(80) NOT NULL,
    label VARCHAR(150) NOT NULL,
    field_type VARCHAR(30) NOT NULL,
    description VARCHAR(500) NULL,
    placeholder VARCHAR(200) NULL,
    default_value VARCHAR(500) NULL,
    is_required BOOLEAN NOT NULL DEFAULT FALSE,
    options_json TEXT NULL,
    validation_json TEXT NULL,
    display_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_workflow_form_fields PRIMARY KEY (id),
    CONSTRAINT uq_workflow_form_fields_def_key UNIQUE (form_definition_id, field_key),
    CONSTRAINT fk_workflow_form_fields_def FOREIGN KEY (form_definition_id)
        REFERENCES workflow_form_definitions (id) ON DELETE CASCADE
);

CREATE INDEX idx_workflow_form_fields_order ON workflow_form_fields (form_definition_id, display_order);

CREATE TABLE workflow_templates (
    id CHAR(36) NOT NULL,
    code VARCHAR(80) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(500) NOT NULL,
    category VARCHAR(80) NOT NULL,
    step_count INT NOT NULL,
    definition_json TEXT NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_workflow_templates PRIMARY KEY (id),
    CONSTRAINT uq_workflow_templates_code UNIQUE (code)
);

CREATE INDEX idx_workflow_templates_active_cat ON workflow_templates (is_active, category);
