# FlowForge Database Design (MySQL 8 + Flyway)

All database schema changes are managed exclusively through **Flyway** SQL migration scripts (`backend/src/main/resources/db/migration/V<N>__<description>.sql`). Manual schema edits in production or local databases are never relied upon.

---

## 1. Design Conventions

- **Database Name**: `flowforge_db`
- **Engine & Charset**: InnoDB, `utf8mb4` (`utf8mb4_unicode_ci`)
- **Primary Keys (ID Strategy)**: **UUID** (`CHAR(36)` in MySQL 8, `java.util.UUID` via `@GeneratedValue(strategy = GenerationType.UUID)` + `@JdbcTypeCode(SqlTypes.CHAR)`).
  - *Why UUIDs?* They prevent predictable sequential ID enumeration in API URLs (`/users/{id}`), avoid key collisions across environments, and keep `CHAR(36)` readable in MySQL Workbench for learning and debugging.
- **Timestamps**: `created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`, `updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP` (managed cleanly via JPA `@PrePersist` / `@PreUpdate`).
- **Multi-Tenant Isolation**: Organization-owned tables include `organization_id` with an index so all queries filter by tenant.
- **Concurrency Protection**: Mutable runtime entities (`workflow_instances`, `tasks`) will include a `version BIGINT NOT NULL DEFAULT 0` column for JPA `@Version` optimistic locking.

---

## 2. Implemented Initial Schema (`V1__create_initial_schema.sql` — Phase 2)

1. **`organizations`**: `id` (`CHAR(36)` PK), `name`, `slug` (`UNIQUE`), `status` (`ACTIVE`, `SUSPENDED`), `created_at`, `updated_at`
2. **`departments`**: `id` (`CHAR(36)` PK), `organization_id` (FK -> `organizations.id`), `name`, `code`, `status` (`ACTIVE`, `INACTIVE`), `created_at`, `updated_at` — `UNIQUE (organization_id, name)`, `UNIQUE (organization_id, code)`
3. **`users`**: `id` (`CHAR(36)` PK), `organization_id` (FK -> `organizations.id`), `department_id` (FK nullable -> `departments.id`), `full_name`, `email` (`UNIQUE`), `password_hash`, `is_active`, `created_at`, `updated_at`
4. **`roles`**: `id` (`CHAR(36)` PK), `name` (`UNIQUE`: `ADMIN`, `REQUESTER`, `APPROVER`, `MANAGER`), `description`, `created_at`, `updated_at` (seeded in `V1`)
5. **`user_roles`**: `user_id` (FK -> `users.id`), `role_id` (FK -> `roles.id`), `assigned_at` — Composite PK `(user_id, role_id)`

---

## 3. Full Planned Tables (21 Tables Across Future Phases)

### A. Identity & Organization
1. **`organizations`**: `id`, `name`, `slug` (UNIQUE), `status` (`ACTIVE`, `SUSPENDED`), timestamps
2. **`departments`**: `id`, `organization_id` (FK), `name`, `code`, `manager_user_id` (FK nullable), `status`, timestamps — UNIQUE `(organization_id, name)`
3. **`users`**: `id`, `organization_id` (FK), `department_id` (FK nullable), `full_name`, `email` (UNIQUE), `password_hash`, `is_active`, timestamps
4. **`roles`**: `id`, `name` (UNIQUE: `ADMIN`, `MANAGER`, `APPROVER`, `REQUESTER`), `description`
5. **`user_roles`**: `user_id` (FK), `role_id` (FK) — Composite PK `(user_id, role_id)`

### B. Workflow Definitions & Dynamic Forms
6. **`workflows`**: `id`, `organization_id` (FK), `name`, `code`, `category`, `description`, `is_template`, `status` (`ACTIVE`, `ARCHIVED`), `created_by` (FK), timestamps — UNIQUE `(organization_id, code)`
7. **`workflow_versions`**: `id`, `workflow_id` (FK), `version_number`, `status` (`DRAFT`, `PUBLISHED`, `ARCHIVED`), `published_by` (FK nullable), `published_at`, timestamps — UNIQUE `(workflow_id, version_number)`
8. **`workflow_steps`**: `id`, `workflow_version_id` (FK), `step_key`, `name`, `step_type` (`START`, `APPROVAL`, `CONDITION`, `NOTIFICATION`, `END`), `assignee_type` (`ROLE`, `USER`, `DEPARTMENT_MANAGER`, `REQUESTER`), `assignee_role_id` (FK nullable), `assignee_user_id` (FK nullable), `config_json`, `pos_x`, `pos_y` — UNIQUE `(workflow_version_id, step_key)`
9. **`workflow_transitions`**: `id`, `workflow_version_id` (FK), `from_step_id` (FK), `to_step_id` (FK), `label`, `condition_expression`, `priority_order`
10. **`form_definitions`**: `id`, `workflow_version_id` (FK UNIQUE), `title`, `description`, timestamps
11. **`form_fields`**: `id`, `form_definition_id` (FK), `field_key`, `label`, `field_type` (`TEXT`, `TEXTAREA`, `NUMBER`, `DATE`, `SELECT`, `CHECKBOX`, `FILE`), `is_required`, `options_json`, `validation_json`, `display_order` — UNIQUE `(form_definition_id, field_key)`

### C. Workflow Execution, Requests, Tasks & Approvals
12. **`workflow_instances`**: `id`, `organization_id` (FK), `request_code` (UNIQUE, e.g. `REQ-2026-0001`), `workflow_version_id` (FK), `requester_id` (FK), `current_step_id` (FK nullable), `status` (`DRAFT`, `IN_PROGRESS`, `CHANGES_REQUESTED`, `APPROVED`, `REJECTED`, `CANCELLED`), `priority`, `version`, `submitted_at`, `completed_at`, timestamps
13. **`form_responses`**: `id`, `workflow_instance_id` (FK), `field_key`, `field_value_json`, timestamps — UNIQUE `(workflow_instance_id, field_key)`
14. **`tasks`**: `id`, `organization_id` (FK), `workflow_instance_id` (FK), `step_id` (FK), `assignee_id` (FK), `title`, `priority` (`LOW`, `MEDIUM`, `HIGH`, `URGENT`), `status` (`PENDING`, `IN_PROGRESS`, `COMPLETED`, `CANCELLED`, `ESCALATED`), `due_at`, `completed_at`, `version`, timestamps
15. **`approvals`**: `id`, `task_id` (FK), `workflow_instance_id` (FK), `actor_id` (FK), `decision` (`APPROVED`, `REJECTED`, `CHANGES_REQUESTED`), `comment`, `decided_at`

### D. SLA Engine & Notifications
16. **`sla_policies`**: `id`, `organization_id` (FK), `workflow_version_id` (FK), `step_id` (FK nullable), `target_hours`, `reminder_before_hours`, `escalation_role_id` (FK nullable), `escalation_user_id` (FK nullable), `is_active`, timestamps
17. **`sla_events`**: `id`, `task_id` (FK), `sla_policy_id` (FK), `event_type` (`REMINDER_SENT`, `BREACHED`, `ESCALATED`), `details`, `triggered_at` — **UNIQUE `(task_id, event_type)`** (prevents duplicate reminders/escalations across scheduler runs)
18. **`notifications`**: `id`, `organization_id` (FK), `user_id` (FK), `type`, `title`, `message`, `reference_type`, `reference_id`, `is_read`, `read_at`, `created_at`
19. **`notification_preferences`**: `id`, `user_id` (FK UNIQUE), `in_app_enabled`, `email_enabled`, `reminder_enabled`, `escalation_enabled`, timestamps

### E. Audit & AI
20. **`audit_events`**: `id`, `organization_id` (FK), `actor_id` (FK nullable), `event_type`, `entity_type`, `entity_id`, `details_json`, `ip_address`, `prev_hash`, `event_hash`, `created_at`
21. **`ai_workflow_generations`**: `id`, `organization_id` (FK), `requested_by` (FK), `provider_name`, `prompt_text`, `generated_json`, `validation_status` (`VALID`, `INVALID`), `validation_errors_json`, `saved_workflow_id` (FK nullable), `created_at`

---

## 4. Migration Rollout

- **Phase 2 (`V1__create_initial_schema.sql` — Implemented)**: `organizations`, `departments`, `users`, `roles`, `user_roles` + seed default roles
- **Phase 3 (`V2__add_revoked_tokens.sql` — Implemented)**: `revoked_tokens` (`id`, `jti`, `user_id`, `expires_at`, `revoked_at`) for server-side JWT logout revocation
- **Phase 4 (`V3__phase4_org_dept_user_invitations.sql` — Implemented)**: Organization contact/industry/status, department description/manager/status, and `invitations`
- **Phase 5 (`V4__phase5_workflows_and_forms.sql` — Implemented)**: `workflows`, `workflow_versions`, `workflow_steps`, `workflow_transitions`, `workflow_form_definitions`, `workflow_form_fields`, `workflow_templates`
- **Phase 6 (`V5__phase6_workflow_execution_engine.sql` — Implemented)**: `workflow_instances`, `workflow_instance_data`, `workflow_execution_events`
- **Phase 7 (`V6__phase7_requests_and_tasks.sql` — Implemented)**: `flow_sequences`, `requests`, `tasks`, `task_assignments`, `request_comments`, `task_comments`, `request_activity`, `task_activity`
- **Phase 8 (`V7__phase8_approval_engine.sql` — Implemented)**: `approvals`, `approval_delegations`, `approval_policy_executions`, `request_revisions`
- **Phase 9–10 (`V8__sla_notifications_audit.sql`)**: `sla_policies`, `sla_events`, `notifications`, `notification_preferences`, `audit_events`
- **Phase 12 (`V9__ai_generations.sql`)**: `ai_workflow_generations`
