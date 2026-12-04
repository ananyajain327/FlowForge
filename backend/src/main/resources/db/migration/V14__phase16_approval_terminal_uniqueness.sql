-- Phase 16 Hardening: prevent duplicate terminal approval decisions per task (F-05)
-- terminal_flag is TRUE for terminal decisions (APPROVED/REJECTED/SENT_BACK) and NULL otherwise.
-- UNIQUE(task_id, terminal_flag) allows many non-terminal rows (NULLs) but only one terminal row per task.
-- Compatible with H2 and MySQL 8.4 (both allow multiple NULLs in a UNIQUE index).

ALTER TABLE approvals ADD COLUMN terminal_flag BOOLEAN NULL;

UPDATE approvals
SET terminal_flag = TRUE
WHERE decision IN ('APPROVED', 'REJECTED', 'SENT_BACK');

ALTER TABLE approvals ADD CONSTRAINT uq_approvals_task_terminal UNIQUE (task_id, terminal_flag);
