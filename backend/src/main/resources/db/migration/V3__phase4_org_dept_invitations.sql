-- ============================================================================
-- FlowForge V3 Schema Migration (Phase 4: Organization, Department & Invitations)
-- ============================================================================

ALTER TABLE organizations ADD COLUMN description VARCHAR(500) NULL;
ALTER TABLE organizations ADD COLUMN contact_email VARCHAR(190) NULL;
ALTER TABLE organizations ADD COLUMN contact_phone VARCHAR(40) NULL;
ALTER TABLE organizations ADD COLUMN industry VARCHAR(100) NULL;

ALTER TABLE departments ADD COLUMN description VARCHAR(500) NULL;
ALTER TABLE departments ADD COLUMN manager_user_id CHAR(36) NULL;
ALTER TABLE departments ADD CONSTRAINT fk_departments_manager FOREIGN KEY (manager_user_id)
    REFERENCES users (id) ON DELETE SET NULL;

CREATE INDEX idx_departments_manager_id ON departments (manager_user_id);

CREATE TABLE invitations (
    id CHAR(36) NOT NULL,
    organization_id CHAR(36) NOT NULL,
    department_id CHAR(36) NULL,
    role_id CHAR(36) NOT NULL,
    invited_by_user_id CHAR(36) NOT NULL,
    email VARCHAR(190) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    status VARCHAR(30) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    accepted_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_invitations PRIMARY KEY (id),
    CONSTRAINT uq_invitations_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_invitations_org FOREIGN KEY (organization_id)
        REFERENCES organizations (id) ON DELETE CASCADE,
    CONSTRAINT fk_invitations_department FOREIGN KEY (department_id)
        REFERENCES departments (id) ON DELETE SET NULL,
    CONSTRAINT fk_invitations_role FOREIGN KEY (role_id)
        REFERENCES roles (id) ON DELETE RESTRICT,
    CONSTRAINT fk_invitations_invited_by FOREIGN KEY (invited_by_user_id)
        REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX idx_invitations_org_status ON invitations (organization_id, status);
CREATE INDEX idx_invitations_org_email ON invitations (organization_id, email);
CREATE INDEX idx_invitations_expires_at ON invitations (expires_at);
