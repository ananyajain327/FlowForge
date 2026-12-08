-- Phase 12.2: Concurrency-safe email outbox claiming and organization-scoped deduplication.
-- claim_token identifies the worker that owns a PROCESSING lease; processing_started_at
-- allows stale leases to be recovered without touching jobs owned by live workers.

ALTER TABLE email_delivery_jobs ADD COLUMN claim_token VARCHAR(36) NULL;
ALTER TABLE email_delivery_jobs ADD COLUMN processing_started_at TIMESTAMP NULL;

-- Replace the global dedup uniqueness with organization-scoped uniqueness.
-- Multiple NULL organization_id values remain allowed, matching existing optional-org jobs.
ALTER TABLE email_delivery_jobs DROP INDEX uq_email_dedup;
ALTER TABLE email_delivery_jobs ADD CONSTRAINT uq_email_org_dedup UNIQUE (organization_id, dedup_key);

CREATE INDEX idx_email_claim_recovery ON email_delivery_jobs(status, processing_started_at);
