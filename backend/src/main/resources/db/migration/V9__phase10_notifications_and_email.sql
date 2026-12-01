-- =============================================================================
-- V9: Phase 10 — Notification System & Reliable Email Delivery
-- H2 + MySQL 8 compatible (CHAR(36) UUIDs, TEXT for templates/errors)
-- =============================================================================

-- ---------------------------------------------------------------------------
-- notifications
-- ---------------------------------------------------------------------------
CREATE TABLE notifications (
    id                  CHAR(36)      NOT NULL,
    organization_id     CHAR(36)      NOT NULL,
    recipient_user_id   CHAR(36)      NOT NULL,
    notification_type   VARCHAR(50)   NOT NULL,
    title               VARCHAR(200)  NOT NULL,
    message             VARCHAR(1000) NOT NULL,
    related_request_id  CHAR(36)      NULL,
    related_task_id     CHAR(36)      NULL,
    related_workflow_id CHAR(36)      NULL,
    action_url          VARCHAR(500)  NULL,
    priority            VARCHAR(20)   NOT NULL DEFAULT 'NORMAL',
    is_read             BOOLEAN       NOT NULL DEFAULT FALSE,
    read_at             TIMESTAMP     NULL,
    delivery_status     VARCHAR(30)   NOT NULL DEFAULT 'DELIVERED',
    dedup_key           VARCHAR(160)  NULL,
    metadata_summary    VARCHAR(500)  NULL,
    created_at          TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT fk_notif_org FOREIGN KEY (organization_id) REFERENCES organizations(id),
    CONSTRAINT fk_notif_recipient FOREIGN KEY (recipient_user_id) REFERENCES users(id),
    CONSTRAINT uq_notif_dedup UNIQUE (organization_id, recipient_user_id, dedup_key)
);

CREATE INDEX idx_notif_recipient_read ON notifications(organization_id, recipient_user_id, is_read, created_at);
CREATE INDEX idx_notif_recipient_type ON notifications(recipient_user_id, notification_type);
CREATE INDEX idx_notif_org_created    ON notifications(organization_id, created_at);

-- ---------------------------------------------------------------------------
-- notification_preferences
-- ---------------------------------------------------------------------------
CREATE TABLE notification_preferences (
    id                       CHAR(36)  NOT NULL,
    organization_id          CHAR(36)  NOT NULL,
    user_id                  CHAR(36)  NOT NULL,
    in_app_enabled           BOOLEAN   NOT NULL DEFAULT TRUE,
    email_enabled            BOOLEAN   NOT NULL DEFAULT TRUE,
    task_assignment_enabled  BOOLEAN   NOT NULL DEFAULT TRUE,
    approval_enabled         BOOLEAN   NOT NULL DEFAULT TRUE,
    request_status_enabled   BOOLEAN   NOT NULL DEFAULT TRUE,
    sla_warning_enabled      BOOLEAN   NOT NULL DEFAULT TRUE,
    escalation_enabled       BOOLEAN   NOT NULL DEFAULT TRUE,
    workflow_update_enabled  BOOLEAN   NOT NULL DEFAULT TRUE,
    created_at               TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at               TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_notification_preferences PRIMARY KEY (id),
    CONSTRAINT fk_np_org  FOREIGN KEY (organization_id) REFERENCES organizations(id),
    CONSTRAINT fk_np_user FOREIGN KEY (user_id)         REFERENCES users(id),
    CONSTRAINT uq_np_org_user UNIQUE (organization_id, user_id)
);

-- ---------------------------------------------------------------------------
-- email_delivery_jobs
-- ---------------------------------------------------------------------------
CREATE TABLE email_delivery_jobs (
    id                CHAR(36)      NOT NULL,
    organization_id   CHAR(36)      NULL,
    recipient_user_id CHAR(36)      NULL,
    recipient_email   VARCHAR(190)  NOT NULL,
    template_name     VARCHAR(60)   NOT NULL,
    subject           VARCHAR(255)  NOT NULL,
    body_html         TEXT          NOT NULL,
    body_text         TEXT          NULL,
    status            VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    retry_count       INT           NOT NULL DEFAULT 0,
    max_retries       INT           NOT NULL DEFAULT 3,
    next_retry_at     TIMESTAMP     NULL,
    last_error        VARCHAR(1000) NULL,
    dedup_key         VARCHAR(160)  NULL,
    sent_at           TIMESTAMP     NULL,
    created_at        TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_email_delivery_jobs PRIMARY KEY (id),
    CONSTRAINT uq_email_dedup UNIQUE (dedup_key)
);

CREATE INDEX idx_email_status_retry ON email_delivery_jobs(status, next_retry_at);
CREATE INDEX idx_email_org_status   ON email_delivery_jobs(organization_id, status, created_at);
