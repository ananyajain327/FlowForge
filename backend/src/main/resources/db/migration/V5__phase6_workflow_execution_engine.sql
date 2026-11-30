-- =============================================================================
-- V5: Phase 6 — Workflow Execution Engine
-- H2 + MySQL compatible (TEXT columns, no JSON type)
-- =============================================================================

-- ---------------------------------------------------------------------------
-- workflow_instances
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS workflow_instances (
    id                   CHAR(36)     NOT NULL,
    workflow_id          CHAR(36)     NOT NULL,
    workflow_version_id  CHAR(36)     NOT NULL,
    organization_id      CHAR(36)     NOT NULL,
    initiated_by_user_id CHAR(36)     NOT NULL,
    current_step_id      CHAR(36)     NULL,
    status               VARCHAR(30)  NOT NULL DEFAULT 'RUNNING',
    idempotency_key      VARCHAR(100) NULL,
    metadata_json        TEXT         NULL,
    started_at           TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at         TIMESTAMP    NULL,
    created_at           TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at           TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version              INT          NOT NULL DEFAULT 0,
    CONSTRAINT pk_workflow_instances PRIMARY KEY (id),
    CONSTRAINT fk_wi_workflow        FOREIGN KEY (workflow_id)          REFERENCES workflows(id),
    CONSTRAINT fk_wi_version         FOREIGN KEY (workflow_version_id)  REFERENCES workflow_versions(id),
    CONSTRAINT fk_wi_initiator       FOREIGN KEY (initiated_by_user_id) REFERENCES users(id),
    CONSTRAINT fk_wi_current_step    FOREIGN KEY (current_step_id)      REFERENCES workflow_steps(id),
    CONSTRAINT uq_wi_idempotency_key UNIQUE (idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_wi_org_id        ON workflow_instances(organization_id);
CREATE INDEX IF NOT EXISTS idx_wi_workflow_id   ON workflow_instances(workflow_id);
CREATE INDEX IF NOT EXISTS idx_wi_initiator     ON workflow_instances(initiated_by_user_id);
CREATE INDEX IF NOT EXISTS idx_wi_status        ON workflow_instances(status);
CREATE INDEX IF NOT EXISTS idx_wi_org_status    ON workflow_instances(organization_id, status);

-- ---------------------------------------------------------------------------
-- workflow_instance_data  (one row per form field per instance)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS workflow_instance_data (
    id          CHAR(36)    NOT NULL,
    instance_id CHAR(36)    NOT NULL,
    field_key   VARCHAR(80) NOT NULL,
    field_value TEXT        NULL,
    field_type  VARCHAR(30) NOT NULL DEFAULT 'TEXT',
    CONSTRAINT pk_workflow_instance_data     PRIMARY KEY (id),
    CONSTRAINT fk_wid_instance               FOREIGN KEY (instance_id) REFERENCES workflow_instances(id),
    CONSTRAINT uq_wid_instance_field         UNIQUE (instance_id, field_key)
);

CREATE INDEX IF NOT EXISTS idx_wid_instance_id ON workflow_instance_data(instance_id);

-- ---------------------------------------------------------------------------
-- workflow_execution_events  (append-only audit log)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS workflow_execution_events (
    id            CHAR(36)      NOT NULL,
    instance_id   CHAR(36)      NOT NULL,
    event_type    VARCHAR(50)   NOT NULL,
    step_id       CHAR(36)      NULL,
    actor_user_id CHAR(36)      NULL,
    description   VARCHAR(1000) NULL,
    metadata_json TEXT          NULL,
    occurred_at   TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_workflow_execution_events PRIMARY KEY (id),
    CONSTRAINT fk_wee_instance              FOREIGN KEY (instance_id)   REFERENCES workflow_instances(id),
    CONSTRAINT fk_wee_step                  FOREIGN KEY (step_id)       REFERENCES workflow_steps(id),
    CONSTRAINT fk_wee_actor                 FOREIGN KEY (actor_user_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_wee_instance_id  ON workflow_execution_events(instance_id);
CREATE INDEX IF NOT EXISTS idx_wee_occurred_at  ON workflow_execution_events(instance_id, occurred_at);
