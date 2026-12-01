-- =============================================================================
-- V12: Phase 12 — AI Workflow Copilot, Conversations & Usage Tracking
-- H2 + MySQL 8 compatible
-- =============================================================================

CREATE TABLE ai_conversations (
    id                  CHAR(36)     NOT NULL,
    organization_id     CHAR(36)     NOT NULL,
    user_id             CHAR(36)     NOT NULL,
    title               VARCHAR(200) NOT NULL,
    mode                VARCHAR(40)  NOT NULL DEFAULT 'CHAT',
    context_entity_type VARCHAR(40)  NULL,
    context_entity_id   CHAR(36)     NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_ai_conversations PRIMARY KEY (id),
    CONSTRAINT fk_aiconv_org  FOREIGN KEY (organization_id) REFERENCES organizations(id),
    CONSTRAINT fk_aiconv_user FOREIGN KEY (user_id)         REFERENCES users(id)
);

CREATE INDEX idx_aiconv_org_user_updated ON ai_conversations(organization_id, user_id, updated_at);

CREATE TABLE ai_messages (
    id                      CHAR(36)    NOT NULL,
    conversation_id         CHAR(36)    NOT NULL,
    organization_id         CHAR(36)    NOT NULL,
    sender_role             VARCHAR(20) NOT NULL,
    content                 TEXT        NOT NULL,
    structured_payload_json TEXT        NULL,
    is_mock                 BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_ai_messages PRIMARY KEY (id),
    CONSTRAINT fk_aimsg_conv FOREIGN KEY (conversation_id) REFERENCES ai_conversations(id) ON DELETE CASCADE
);

CREATE INDEX idx_aimsg_conv_created ON ai_messages(conversation_id, created_at);

CREATE TABLE ai_usage_logs (
    id                 CHAR(36)       NOT NULL,
    organization_id    CHAR(36)       NOT NULL,
    user_id            CHAR(36)       NOT NULL,
    feature_type       VARCHAR(50)    NOT NULL,
    provider           VARCHAR(40)    NOT NULL,
    model              VARCHAR(80)    NOT NULL,
    prompt_tokens      INT            NULL,
    completion_tokens  INT            NULL,
    total_tokens       INT            NULL,
    estimated_cost_usd DECIMAL(12, 6) NULL,
    latency_ms         BIGINT         NOT NULL DEFAULT 0,
    success            BOOLEAN        NOT NULL DEFAULT TRUE,
    mock_mode          BOOLEAN        NOT NULL DEFAULT FALSE,
    error_message      VARCHAR(500)   NULL,
    created_at         TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_ai_usage_logs PRIMARY KEY (id)
);

CREATE INDEX idx_aiusage_org_created ON ai_usage_logs(organization_id, created_at);
CREATE INDEX idx_aiusage_org_feature ON ai_usage_logs(organization_id, feature_type);
CREATE INDEX idx_aiusage_org_user    ON ai_usage_logs(organization_id, user_id, created_at);
