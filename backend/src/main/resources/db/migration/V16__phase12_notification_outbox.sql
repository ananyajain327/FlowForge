-- Phase 12.5B: Durable notification event outbox (business-tx insert, async worker later)
CREATE TABLE notification_outbox_events (
    id                    CHAR(36)      NOT NULL,
    organization_id       CHAR(36)      NOT NULL,
    recipient_user_id     CHAR(36)      NULL,
    notification_type     VARCHAR(50)   NOT NULL,
    event_type            VARCHAR(60)   NOT NULL DEFAULT 'NOTIFICATION_REQUESTED',
    payload_version       INT           NOT NULL DEFAULT 1,
    payload_json          TEXT          NOT NULL,
    event_key             VARCHAR(160)  NOT NULL,
    dedup_key             VARCHAR(160)  NULL,
    status                VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    retry_count           INT           NOT NULL DEFAULT 0,
    max_retries           INT           NOT NULL DEFAULT 3,
    next_retry_at         TIMESTAMP     NULL,
    last_error            VARCHAR(1000) NULL,
    claim_token           VARCHAR(36)   NULL,
    processing_started_at TIMESTAMP     NULL,
    processed_at          TIMESTAMP     NULL,
    created_at            TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at            TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_notification_outbox_events PRIMARY KEY (id),
    CONSTRAINT uq_notif_outbox_org_event_key UNIQUE (organization_id, event_key)
);

CREATE INDEX idx_notif_outbox_status_retry ON notification_outbox_events(status, next_retry_at, created_at);
CREATE INDEX idx_notif_outbox_claim_recovery ON notification_outbox_events(status, processing_started_at);
CREATE INDEX idx_notif_outbox_org_created ON notification_outbox_events(organization_id, created_at);
