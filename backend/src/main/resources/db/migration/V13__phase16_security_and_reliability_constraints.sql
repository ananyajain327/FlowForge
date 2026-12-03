-- Phase 16 Hardening: Org-scoped uniqueness for idempotency keys and sequential request/task numbers
ALTER TABLE requests DROP CONSTRAINT uq_requests_idempotency;
ALTER TABLE requests ADD CONSTRAINT uq_requests_org_idempotency UNIQUE (organization_id, idempotency_key);

ALTER TABLE requests DROP CONSTRAINT uq_requests_number;
ALTER TABLE requests ADD CONSTRAINT uq_requests_org_number UNIQUE (organization_id, request_number);

ALTER TABLE tasks DROP CONSTRAINT uq_tasks_number;
ALTER TABLE tasks ADD CONSTRAINT uq_tasks_org_number UNIQUE (organization_id, task_number);

ALTER TABLE workflow_instances DROP CONSTRAINT uq_wi_idempotency_key;
ALTER TABLE workflow_instances ADD CONSTRAINT uq_wi_org_idempotency UNIQUE (organization_id, idempotency_key);
