-- =============================================================================
-- V11: Phase 11 — Analytics & Business Intelligence Composite Indexes
-- H2 + MySQL 8 compatible
-- =============================================================================

CREATE INDEX idx_req_analytics_org_created_status ON requests(organization_id, created_at, status);
CREATE INDEX idx_req_analytics_org_dept_status    ON requests(organization_id, department_id, status);
CREATE INDEX idx_req_analytics_org_wf_status      ON requests(organization_id, workflow_id, status);

CREATE INDEX idx_app_analytics_org_decided_dec    ON approvals(organization_id, decided_at, decision);

CREATE INDEX idx_task_analytics_org_status_user   ON tasks(organization_id, status, assigned_user_id);

CREATE INDEX idx_sla_analytics_org_started_status ON sla_tracking_records(organization_id, started_at, status);
CREATE INDEX idx_esc_analytics_org_at_level       ON escalations(organization_id, escalated_at, escalation_level);
