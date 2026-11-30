-- =============================================================================
-- V6: Phase 7 — Request Management, Task Assignment, Task Inbox, Comments & Activity
-- H2 + MySQL compatible (TEXT columns, CHAR(36) UUIDs)
-- =============================================================================

-- ---------------------------------------------------------------------------
-- flow_sequences: Concurrency-safe per-org, per-year human-readable numbering
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS flow_sequences (
    organization_id CHAR(36)    NOT NULL,
    seq_type        VARCHAR(20) NOT NULL,
    seq_year        INT         NOT NULL,
    next_val        BIGINT      NOT NULL DEFAULT 1,
    CONSTRAINT pk_flow_sequences PRIMARY KEY (organization_id, seq_type, seq_year)
);

-- ---------------------------------------------------------------------------
-- requests
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS requests (
    id                    CHAR(36)      NOT NULL,
    request_number        VARCHAR(40)   NOT NULL,
    organization_id       CHAR(36)      NOT NULL,
    department_id         CHAR(36)      NULL,
    workflow_id           CHAR(36)      NOT NULL,
    workflow_version_id   CHAR(36)      NULL,
    workflow_instance_id  CHAR(36)      NULL,
    requester_user_id     CHAR(36)      NOT NULL,
    title                 VARCHAR(200)  NOT NULL,
    description           VARCHAR(1000) NULL,
    status                VARCHAR(30)   NOT NULL DEFAULT 'DRAFT',
    draft_form_data_json  TEXT          NULL,
    idempotency_key       VARCHAR(100)  NULL,
    submitted_at          TIMESTAMP     NULL,
    completed_at          TIMESTAMP     NULL,
    created_at            TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at            TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version               INT           NOT NULL DEFAULT 0,
    CONSTRAINT pk_requests               PRIMARY KEY (id),
    CONSTRAINT uq_requests_number        UNIQUE (request_number),
    CONSTRAINT uq_requests_instance_id   UNIQUE (workflow_instance_id),
    CONSTRAINT uq_requests_idempotency   UNIQUE (idempotency_key),
    CONSTRAINT fk_req_department         FOREIGN KEY (department_id)        REFERENCES departments(id),
    CONSTRAINT fk_req_workflow           FOREIGN KEY (workflow_id)          REFERENCES workflows(id),
    CONSTRAINT fk_req_workflow_version   FOREIGN KEY (workflow_version_id)  REFERENCES workflow_versions(id),
    CONSTRAINT fk_req_workflow_instance  FOREIGN KEY (workflow_instance_id) REFERENCES workflow_instances(id),
    CONSTRAINT fk_req_requester          FOREIGN KEY (requester_user_id)    REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_req_org_id       ON requests(organization_id);
CREATE INDEX IF NOT EXISTS idx_req_requester    ON requests(organization_id, requester_user_id);
CREATE INDEX IF NOT EXISTS idx_req_status       ON requests(organization_id, status);
CREATE INDEX IF NOT EXISTS idx_req_workflow     ON requests(organization_id, workflow_id);
CREATE INDEX IF NOT EXISTS idx_req_department   ON requests(organization_id, department_id);

-- ---------------------------------------------------------------------------
-- tasks
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tasks (
    id                      CHAR(36)      NOT NULL,
    task_number             VARCHAR(40)   NOT NULL,
    organization_id         CHAR(36)      NOT NULL,
    request_id              CHAR(36)      NULL,
    workflow_instance_id    CHAR(36)      NOT NULL,
    workflow_step_id        CHAR(36)      NOT NULL,
    assigned_user_id        CHAR(36)      NULL,
    assigned_role_id        CHAR(36)      NULL,
    assigned_department_id  CHAR(36)      NULL,
    title                   VARCHAR(200)  NOT NULL,
    description             VARCHAR(1000) NULL,
    task_type               VARCHAR(30)   NOT NULL DEFAULT 'APPROVAL',
    priority                VARCHAR(20)   NOT NULL DEFAULT 'NORMAL',
    status                  VARCHAR(30)   NOT NULL DEFAULT 'PENDING',
    due_at                  TIMESTAMP     NULL,
    assigned_at             TIMESTAMP     NULL,
    completed_at            TIMESTAMP     NULL,
    created_at              TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version                 INT           NOT NULL DEFAULT 0,
    CONSTRAINT pk_tasks                  PRIMARY KEY (id),
    CONSTRAINT uq_tasks_number           UNIQUE (task_number),
    CONSTRAINT fk_task_request           FOREIGN KEY (request_id)             REFERENCES requests(id),
    CONSTRAINT fk_task_instance          FOREIGN KEY (workflow_instance_id)   REFERENCES workflow_instances(id),
    CONSTRAINT fk_task_step              FOREIGN KEY (workflow_step_id)       REFERENCES workflow_steps(id),
    CONSTRAINT fk_task_assigned_user     FOREIGN KEY (assigned_user_id)       REFERENCES users(id),
    CONSTRAINT fk_task_assigned_role     FOREIGN KEY (assigned_role_id)       REFERENCES roles(id),
    CONSTRAINT fk_task_assigned_dept     FOREIGN KEY (assigned_department_id) REFERENCES departments(id)
);

CREATE INDEX IF NOT EXISTS idx_task_org_status   ON tasks(organization_id, status);
CREATE INDEX IF NOT EXISTS idx_task_assigned_usr ON tasks(organization_id, assigned_user_id, status);
CREATE INDEX IF NOT EXISTS idx_task_assigned_rol ON tasks(organization_id, assigned_role_id, status);
CREATE INDEX IF NOT EXISTS idx_task_request      ON tasks(request_id);
CREATE INDEX IF NOT EXISTS idx_task_instance     ON tasks(workflow_instance_id, workflow_step_id);
CREATE INDEX IF NOT EXISTS idx_task_due_at       ON tasks(organization_id, due_at);

-- ---------------------------------------------------------------------------
-- task_assignments
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS task_assignments (
    id                  CHAR(36)    NOT NULL,
    task_id             CHAR(36)    NOT NULL,
    organization_id     CHAR(36)    NOT NULL,
    assignee_user_id    CHAR(36)    NULL,
    assignee_role_id    CHAR(36)    NULL,
    assigned_by_user_id CHAR(36)    NULL,
    action              VARCHAR(30) NOT NULL,
    notes               VARCHAR(500) NULL,
    assigned_at         TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_task_assignments       PRIMARY KEY (id),
    CONSTRAINT fk_ta_task                FOREIGN KEY (task_id)             REFERENCES tasks(id),
    CONSTRAINT fk_ta_assignee_user       FOREIGN KEY (assignee_user_id)    REFERENCES users(id),
    CONSTRAINT fk_ta_assignee_role       FOREIGN KEY (assignee_role_id)    REFERENCES roles(id),
    CONSTRAINT fk_ta_assigned_by         FOREIGN KEY (assigned_by_user_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_ta_task_id ON task_assignments(task_id);

-- ---------------------------------------------------------------------------
-- request_comments
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS request_comments (
    id              CHAR(36)      NOT NULL,
    request_id      CHAR(36)      NOT NULL,
    organization_id CHAR(36)      NOT NULL,
    author_user_id  CHAR(36)      NOT NULL,
    body            VARCHAR(2000) NOT NULL,
    created_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_request_comments PRIMARY KEY (id),
    CONSTRAINT fk_rc_request       FOREIGN KEY (request_id)     REFERENCES requests(id),
    CONSTRAINT fk_rc_author        FOREIGN KEY (author_user_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_rc_request_id ON request_comments(request_id);

-- ---------------------------------------------------------------------------
-- task_comments
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS task_comments (
    id              CHAR(36)      NOT NULL,
    task_id         CHAR(36)      NOT NULL,
    organization_id CHAR(36)      NOT NULL,
    author_user_id  CHAR(36)      NOT NULL,
    body            VARCHAR(2000) NOT NULL,
    created_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_task_comments PRIMARY KEY (id),
    CONSTRAINT fk_tc_task       FOREIGN KEY (task_id)        REFERENCES tasks(id),
    CONSTRAINT fk_tc_author     FOREIGN KEY (author_user_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_tc_task_id ON task_comments(task_id);

-- ---------------------------------------------------------------------------
-- request_activity
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS request_activity (
    id              CHAR(36)      NOT NULL,
    request_id      CHAR(36)      NOT NULL,
    organization_id CHAR(36)      NOT NULL,
    actor_user_id   CHAR(36)      NULL,
    action          VARCHAR(60)   NOT NULL,
    details         VARCHAR(1000) NULL,
    occurred_at     TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_request_activity PRIMARY KEY (id),
    CONSTRAINT fk_ra_request       FOREIGN KEY (request_id)    REFERENCES requests(id),
    CONSTRAINT fk_ra_actor         FOREIGN KEY (actor_user_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_ra_request_id ON request_activity(request_id, occurred_at);

-- ---------------------------------------------------------------------------
-- task_activity
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS task_activity (
    id              CHAR(36)      NOT NULL,
    task_id         CHAR(36)      NOT NULL,
    organization_id CHAR(36)      NOT NULL,
    actor_user_id   CHAR(36)      NULL,
    action          VARCHAR(60)   NOT NULL,
    details         VARCHAR(1000) NULL,
    occurred_at     TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_task_activity PRIMARY KEY (id),
    CONSTRAINT fk_tact_task       FOREIGN KEY (task_id)       REFERENCES tasks(id),
    CONSTRAINT fk_tact_actor      FOREIGN KEY (actor_user_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_tact_task_id ON task_activity(task_id, occurred_at);
