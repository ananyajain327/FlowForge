-- ============================================================================
-- FlowForge V1 Initial Schema (Phase 2 Foundation)
-- Tables: organizations, departments, users, roles, user_roles
-- ID Strategy: UUID stored as CHAR(36) for global uniqueness and URL safety
-- ============================================================================

CREATE TABLE organizations (
    id CHAR(36) NOT NULL,
    name VARCHAR(150) NOT NULL,
    slug VARCHAR(100) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_organizations PRIMARY KEY (id),
    CONSTRAINT uq_organizations_slug UNIQUE (slug)
);

CREATE INDEX idx_organizations_status ON organizations (status);

CREATE TABLE departments (
    id CHAR(36) NOT NULL,
    organization_id CHAR(36) NOT NULL,
    name VARCHAR(120) NOT NULL,
    code VARCHAR(50) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_departments PRIMARY KEY (id),
    CONSTRAINT fk_departments_org FOREIGN KEY (organization_id)
        REFERENCES organizations (id) ON DELETE RESTRICT,
    CONSTRAINT uq_departments_org_name UNIQUE (organization_id, name),
    CONSTRAINT uq_departments_org_code UNIQUE (organization_id, code)
);

CREATE INDEX idx_departments_org_id ON departments (organization_id);
CREATE INDEX idx_departments_org_status ON departments (organization_id, status);

CREATE TABLE users (
    id CHAR(36) NOT NULL,
    organization_id CHAR(36) NOT NULL,
    department_id CHAR(36) NULL,
    full_name VARCHAR(150) NOT NULL,
    email VARCHAR(190) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT fk_users_org FOREIGN KEY (organization_id)
        REFERENCES organizations (id) ON DELETE RESTRICT,
    CONSTRAINT fk_users_department FOREIGN KEY (department_id)
        REFERENCES departments (id) ON DELETE SET NULL
);

CREATE INDEX idx_users_org_id ON users (organization_id);
CREATE INDEX idx_users_department_id ON users (department_id);
CREATE INDEX idx_users_org_active ON users (organization_id, is_active);

CREATE TABLE roles (
    id CHAR(36) NOT NULL,
    name VARCHAR(50) NOT NULL,
    description VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_roles PRIMARY KEY (id),
    CONSTRAINT uq_roles_name UNIQUE (name)
);

CREATE TABLE user_roles (
    user_id CHAR(36) NOT NULL,
    role_id CHAR(36) NOT NULL,
    assigned_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_user_roles PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id)
        REFERENCES roles (id) ON DELETE RESTRICT
);

CREATE INDEX idx_user_roles_role_id ON user_roles (role_id);

-- Seed core platform roles
INSERT INTO roles (id, name, description) VALUES
    ('11111111-1111-4111-8111-111111111101', 'ADMIN', 'Organization administrator with full configuration and audit access'),
    ('11111111-1111-4111-8111-111111111102', 'REQUESTER', 'Submits requests, tracks progress, and responds to change requests'),
    ('11111111-1111-4111-8111-111111111103', 'APPROVER', 'Reviews assigned approval tasks and records decisions'),
    ('11111111-1111-4111-8111-111111111104', 'MANAGER', 'Monitors team tasks, handles SLA escalations, and reassigns tasks');
