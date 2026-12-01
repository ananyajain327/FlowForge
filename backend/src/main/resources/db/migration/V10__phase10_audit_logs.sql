-- =============================================================================
-- V10: Phase 10 — Centralized Audit Log System (Append-Only + Hash Chain)
-- No cascading deletes from users/departments/requests/workflows so historical
-- audit records remain intact even if referenced entities are deactivated/removed.
-- =============================================================================

CREATE TABLE audit_logs (
    id              CHAR(36)      NOT NULL,
    organization_id CHAR(36)      NOT NULL,
    actor_user_id   CHAR(36)      NULL,
    actor_name      VARCHAR(150)  NULL,
    actor_role      VARCHAR(100)  NULL,
    department_id   CHAR(36)      NULL,
    department_name VARCHAR(120)  NULL,
    action          VARCHAR(80)   NOT NULL,
    entity_type     VARCHAR(60)   NOT NULL,
    entity_id       VARCHAR(80)   NULL,
    entity_display  VARCHAR(200)  NULL,
    outcome         VARCHAR(20)   NOT NULL DEFAULT 'SUCCESS',
    reason          VARCHAR(1000) NULL,
    ip_address      VARCHAR(64)   NULL,
    correlation_id  VARCHAR(64)   NULL,
    previous_state  TEXT          NULL,
    new_state       TEXT          NULL,
    metadata        TEXT          NULL,
    sequence_number BIGINT        NOT NULL,
    previous_hash   VARCHAR(64)   NULL,
    record_hash     VARCHAR(64)   NOT NULL,
    created_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_audit_logs PRIMARY KEY (id),
    CONSTRAINT uq_audit_org_seq UNIQUE (organization_id, sequence_number)
);

CREATE INDEX idx_audit_org_created ON audit_logs(organization_id, created_at);
CREATE INDEX idx_audit_org_action  ON audit_logs(organization_id, action);
CREATE INDEX idx_audit_org_entity  ON audit_logs(organization_id, entity_type);
CREATE INDEX idx_audit_org_actor   ON audit_logs(organization_id, actor_user_id);
CREATE INDEX idx_audit_org_outcome ON audit_logs(organization_id, outcome);
CREATE INDEX idx_audit_org_dept    ON audit_logs(organization_id, department_id);
