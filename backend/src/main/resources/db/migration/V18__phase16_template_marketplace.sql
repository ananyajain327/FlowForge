-- Phase 16B: Workflow Templates Marketplace (tags, org-private templates, visibility)
ALTER TABLE workflow_templates ADD COLUMN organization_id CHAR(36) NULL;
ALTER TABLE workflow_templates ADD COLUMN tags VARCHAR(500) NULL;
ALTER TABLE workflow_templates ADD COLUMN is_public BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE workflow_templates ADD COLUMN created_by_user_id CHAR(36) NULL;

CREATE INDEX idx_wf_tpl_org_public ON workflow_templates (organization_id, is_public, is_active);
