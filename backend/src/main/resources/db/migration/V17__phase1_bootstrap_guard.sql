-- Phase 1: singleton guard to make controlled bootstrap atomic across concurrent requests.
CREATE TABLE bootstrap_guard (
    id SMALLINT PRIMARY KEY,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_bootstrap_guard_singleton CHECK (id = 1)
);

INSERT INTO bootstrap_guard (id) VALUES (1);