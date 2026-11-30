-- =============================================================================
-- V8: Phase 9 — SLA Management & Automated Escalation Engine
-- H2 + MySQL compatible (CHAR(36) UUIDs, TEXT for JSON)
-- =============================================================================

-- ---------------------------------------------------------------------------
-- sla_policies
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sla_policies (
    id                        CHAR(36)     NOT NULL,
    organization_id           CHAR(36)     NOT NULL,
    name                      VARCHAR(150) NOT NULL,
    description               VARCHAR(500) NULL,
    workflow_id               CHAR(36)     NULL,
    workflow_step_id          CHAR(36)     NULL,
    duration_value            INT          NOT NULL,
    duration_unit             VARCHAR(20)  NOT NULL DEFAULT 'HOURS',
    warning_threshold_percent INT          NOT NULL DEFAULT 75,
    priority_durations_json   TEXT         NULL,
    escalation_enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    max_escalation_level      INT          NOT NULL DEFAULT 3,
    active                    BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at                TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at                TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_sla_policies     PRIMARY KEY (id),
    CONSTRAINT fk_sp_workflow      FOREIGN KEY (workflow_id)      REFERENCES workflows(id),
    CONSTRAINT fk_sp_workflow_step FOREIGN KEY (workflow_step_id) REFERENCES workflow_steps(id)
);

CREATE INDEX IF NOT EXISTS idx_sp_org_active ON sla_policies(organization_id, active);
CREATE INDEX IF NOT EXISTS idx_sp_step       ON sla_policies(workflow_step_id);
CREATE INDEX IF NOT EXISTS idx_sp_workflow   ON sla_policies(workflow_id);

-- ---------------------------------------------------------------------------
-- sla_escalation_rules
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sla_escalation_rules (
    id                            CHAR(36)    NOT NULL,
    sla_policy_id                 CHAR(36)    NOT NULL,
    organization_id               CHAR(36)    NOT NULL,
    escalation_level              INT         NOT NULL,
    delay_after_deadline_minutes  INT         NOT NULL DEFAULT 60,
    target_type                   VARCHAR(40) NOT NULL,
    target_user_id                CHAR(36)    NULL,
    reassign_task                 BOOLEAN     NOT NULL DEFAULT FALSE,
    CONSTRAINT pk_sla_escalation_rules PRIMARY KEY (id),
    CONSTRAINT uq_ser_policy_level     UNIQUE (sla_policy_id, escalation_level),
    CONSTRAINT fk_ser_policy           FOREIGN KEY (sla_policy_id)  REFERENCES sla_policies(id) ON DELETE CASCADE,
    CONSTRAINT fk_ser_target_user      FOREIGN KEY (target_user_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_ser_policy ON sla_escalation_rules(sla_policy_id);

-- ---------------------------------------------------------------------------
-- sla_tracking_records
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sla_tracking_records (
    id                        CHAR(36)    NOT NULL,
    organization_id           CHAR(36)    NOT NULL,
    task_id                   CHAR(36)    NOT NULL,
    request_id                CHAR(36)    NULL,
    workflow_instance_id      CHAR(36)    NOT NULL,
    workflow_step_id          CHAR(36)    NOT NULL,
    sla_policy_id             CHAR(36)    NULL,
    assigned_user_id          CHAR(36)    NULL,
    started_at                TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    due_at                    TIMESTAMP   NOT NULL,
    warning_at                TIMESTAMP   NOT NULL,
    paused_at                 TIMESTAMP   NULL,
    total_paused_seconds      BIGINT      NOT NULL DEFAULT 0,
    completed_at              TIMESTAMP   NULL,
    actual_duration_seconds   BIGINT      NULL,
    within_sla                BOOLEAN     NULL,
    status                    VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    overdue                   BOOLEAN     NOT NULL DEFAULT FALSE,
    current_escalation_level  INT         NOT NULL DEFAULT 0,
    last_escalated_at         TIMESTAMP   NULL,
    updated_at                TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version                   INT         NOT NULL DEFAULT 0,
    CONSTRAINT pk_sla_tracking_records PRIMARY KEY (id),
    CONSTRAINT uq_str_task             UNIQUE (task_id),
    CONSTRAINT fk_str_task             FOREIGN KEY (task_id)              REFERENCES tasks(id),
    CONSTRAINT fk_str_request          FOREIGN KEY (request_id)           REFERENCES requests(id),
    CONSTRAINT fk_str_instance         FOREIGN KEY (workflow_instance_id) REFERENCES workflow_instances(id),
    CONSTRAINT fk_str_step             FOREIGN KEY (workflow_step_id)     REFERENCES workflow_steps(id),
    CONSTRAINT fk_str_policy           FOREIGN KEY (sla_policy_id)        REFERENCES sla_policies(id),
    CONSTRAINT fk_str_assigned_user    FOREIGN KEY (assigned_user_id)     REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_str_org_status   ON sla_tracking_records(organization_id, status);
CREATE INDEX IF NOT EXISTS idx_str_due_at       ON sla_tracking_records(status, due_at);
CREATE INDEX IF NOT EXISTS idx_str_warning_at   ON sla_tracking_records(status, warning_at);
CREATE INDEX IF NOT EXISTS idx_str_instance     ON sla_tracking_records(workflow_instance_id);

-- ---------------------------------------------------------------------------
-- sla_events
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sla_events (
    id               CHAR(36)      NOT NULL,
    organization_id  CHAR(36)      NOT NULL,
    sla_record_id    CHAR(36)      NOT NULL,
    task_id          CHAR(36)      NOT NULL,
    event_type       VARCHAR(40)   NOT NULL,
    details          VARCHAR(1000) NULL,
    occurred_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_sla_events   PRIMARY KEY (id),
    CONSTRAINT fk_se_record    FOREIGN KEY (sla_record_id) REFERENCES sla_tracking_records(id),
    CONSTRAINT fk_se_task      FOREIGN KEY (task_id)       REFERENCES tasks(id)
);

CREATE INDEX IF NOT EXISTS idx_se_task_id   ON sla_events(task_id, occurred_at);
CREATE INDEX IF NOT EXISTS idx_se_record_id ON sla_events(sla_record_id, occurred_at);

-- ---------------------------------------------------------------------------
-- escalations
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS escalations (
    id                CHAR(36)      NOT NULL,
    organization_id   CHAR(36)      NOT NULL,
    sla_record_id     CHAR(36)      NOT NULL,
    task_id           CHAR(36)      NOT NULL,
    request_id        CHAR(36)      NULL,
    escalation_level  INT           NOT NULL,
    target_type       VARCHAR(40)   NOT NULL,
    target_user_id    CHAR(36)      NULL,
    notes             VARCHAR(1000) NULL,
    escalated_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_escalations          PRIMARY KEY (id),
    CONSTRAINT uq_esc_record_level     UNIQUE (sla_record_id, escalation_level),
    CONSTRAINT fk_esc_record           FOREIGN KEY (sla_record_id)  REFERENCES sla_tracking_records(id),
    CONSTRAINT fk_esc_task             FOREIGN KEY (task_id)        REFERENCES tasks(id),
    CONSTRAINT fk_esc_request          FOREIGN KEY (request_id)     REFERENCES requests(id),
    CONSTRAINT fk_esc_target_user      FOREIGN KEY (target_user_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_esc_org_at   ON escalations(organization_id, escalated_at);
CREATE INDEX IF NOT EXISTS idx_esc_task     ON escalations(task_id);
