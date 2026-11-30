-- ============================================================================
-- FlowForge V2 Schema Migration (Phase 3: JWT Logout Revocation)
-- Stores revoked token IDs (jti) until their natural expiration time.
-- ============================================================================

CREATE TABLE revoked_tokens (
    id CHAR(36) NOT NULL,
    jti VARCHAR(64) NOT NULL,
    user_id CHAR(36) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    revoked_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_revoked_tokens PRIMARY KEY (id),
    CONSTRAINT uq_revoked_tokens_jti UNIQUE (jti),
    CONSTRAINT fk_revoked_tokens_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX idx_revoked_tokens_expires_at ON revoked_tokens (expires_at);
CREATE INDEX idx_revoked_tokens_user_id ON revoked_tokens (user_id);
