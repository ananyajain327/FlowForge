-- =============================================================================
-- V7: Phase 8 — Approval Engine, Policies, Delegations & Request Revisions
-- H2 + MySQL compatible (CHAR(36) UUIDs, TEXT for JSON)
-- =============================================================================

-- ---------------------------------------------------------------------------
-- approvals (immutable decision records)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS approvals (
    id                      CHAR(36)      NOT NULL,
    organization_id         CHAR(36)      NOT NULL,
    request_id              CHAR(36)      NULL,
    workflow_instance_id    CHAR(36)      NOT NULL,
    task_id                 CHAR(36)      NOT NULL,
    workflow_step_id        CHAR(36)      NOT NULL,
    approver_user_id        CHAR(36)      NOT NULL,
    decision                VARCHAR(30)   NOT NULL,
    comments                VARCHAR(2000) NULL,
    reason                  VARCHAR(1000) NULL,
    internal_only           BOOLEAN       NOT NULL DEFAULT FALSE,
    delegated_from_user_id  CHAR(36)      NULL,
    delegated_to_user_id    CHAR(36)      NULL,
    decided_at              TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_approvals              PRIMARY KEY (id),
    CONSTRAINT fk_app_request            FOREIGN KEY (request_id)             REFERENCES requests(id),
    CONSTRAINT fk_app_instance           FOREIGN KEY (workflow_instance_id)   REFERENCES workflow_instances(id),
    CONSTRAINT fk_app_task               FOREIGN KEY (task_id)                REFERENCES tasks(id),
    CONSTRAINT fk_app_step               FOREIGN KEY (workflow_step_id)       REFERENCES workflow_steps(id),
    CONSTRAINT fk_app_approver           FOREIGN KEY (approver_user_id)       REFERENCES users(id),
    CONSTRAINT fk_app_del_from           FOREIGN KEY (delegated_from_user_id) REFERENCES users(id),
    CONSTRAINT fk_app_del_to             FOREIGN KEY (delegated_to_user_id)   REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_app_org_req    ON approvals(organization_id, request_id);
CREATE INDEX IF NOT EXISTS idx_app_task       ON approvals(task_id);
CREATE INDEX IF NOT EXISTS idx_app_instance   ON approvals(workflow_instance_id, workflow_step_id);
CREATE INDEX IF NOT EXISTS idx_app_approver   ON approvals(organization_id, approver_user_id);

-- ---------------------------------------------------------------------------
-- approval_delegations
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS approval_delegations (
    id              CHAR(36)      NOT NULL,
    organization_id CHAR(36)      NOT NULL,
    task_id         CHAR(36)      NOT NULL,
    from_user_id    CHAR(36)      NOT NULL,
    to_user_id      CHAR(36)      NOT NULL,
    reason          VARCHAR(1000) NULL,
    delegated_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_approval_delegations PRIMARY KEY (id),
    CONSTRAINT fk_ad_task                FOREIGN KEY (task_id)      REFERENCES tasks(id),
    CONSTRAINT fk_ad_from                FOREIGN KEY (from_user_id) REFERENCES users(id),
    CONSTRAINT fk_ad_to                  FOREIGN KEY (to_user_id)   REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_ad_task_id ON approval_delegations(task_id);

-- ---------------------------------------------------------------------------
-- approval_policy_executions
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS approval_policy_executions (
    id                      CHAR(36)    NOT NULL,
    organization_id         CHAR(36)    NOT NULL,
    workflow_instance_id    CHAR(36)    NOT NULL,
    workflow_step_id        CHAR(36)    NOT NULL,
    round_number            INT         NOT NULL DEFAULT 1,
    policy                  VARCHAR(30) NOT NULL,
    required_count          INT         NOT NULL DEFAULT 1,
    approved_count          INT         NOT NULL DEFAULT 0,
    rejected_count          INT         NOT NULL DEFAULT 0,
    current_sequence_index  INT         NOT NULL DEFAULT 0,
    approver_ids_json       TEXT        NULL,
    status                  VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    updated_at              TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version                 INT         NOT NULL DEFAULT 0,
    CONSTRAINT pk_approval_policy_exec   PRIMARY KEY (id),
    CONSTRAINT uq_ape_inst_step_round    UNIQUE (workflow_instance_id, workflow_step_id, round_number),
    CONSTRAINT fk_ape_instance           FOREIGN KEY (workflow_instance_id) REFERENCES workflow_instances(id),
    CONSTRAINT fk_ape_step               FOREIGN KEY (workflow_step_id)     REFERENCES workflow_steps(id)
);

CREATE INDEX IF NOT EXISTS idx_ape_inst_step ON approval_policy_executions(workflow_instance_id, workflow_step_id);

-- ---------------------------------------------------------------------------
-- request_revisions
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS request_revisions (
    id                      CHAR(36)      NOT NULL,
    organization_id         CHAR(36)      NOT NULL,
    request_id              CHAR(36)      NOT NULL,
    revision_number         INT           NOT NULL,
    submitted_by_user_id    CHAR(36)      NOT NULL,
    form_data_json          TEXT          NOT NULL,
    notes                   VARCHAR(1000) NULL,
    created_at              TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_request_revisions      PRIMARY KEY (id),
    CONSTRAINT uq_rr_req_rev             UNIQUE (request_id, revision_number),
    CONSTRAINT fk_rr_request             FOREIGN KEY (request_id)           REFERENCES requests(id),
    CONSTRAINT fk_rr_user                FOREIGN KEY (submitted_by_user_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_rr_request_id ON request_revisions(request_id);
