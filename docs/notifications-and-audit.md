# FlowForge — Phase 10: Notification System, Email Delivery & Audit Trail

## 1. Notification Architecture
FlowForge uses a centralized, event-driven notification pipeline:
- Domain modules (`request`, `task`, `approval`, `sla`, `workflow`, `invitation`, `user`) publish `FlowForgeNotificationEvent` via Spring's `ApplicationEventPublisher`, avoiding circular dependencies.
- `NotificationEventListener` processes events and delegates to `NotificationService` inside a safe `try/catch` boundary so notification or email failures never break core business transactions.
- Deduplication is enforced via `dedup_key` (`uq_notif_dedup` on `(organization_id, recipient_user_id, dedup_key)`).
- User preferences (`notification_preferences`) are respected per user and organization, while `critical = true` / `SYSTEM_ALERT` notifications are never suppressed.

### Supported Notification Events
- **Requests**: `REQUEST_SUBMITTED`, `REQUEST_APPROVED`, `REQUEST_REJECTED`, `REQUEST_SENT_BACK`, `REQUEST_INFORMATION_REQUIRED`, `REQUEST_RESUBMITTED`, `REQUEST_COMPLETED`, `REQUEST_CANCELLED`
- **Tasks**: `TASK_ASSIGNED`, `TASK_REASSIGNED`, `TASK_DELEGATED`, `APPROVAL_PENDING`, `TASK_APPROVED`, `TASK_REJECTED`, `TASK_SENT_BACK`, `INFORMATION_REQUESTED`
- **SLA & Escalations**: `SLA_WARNING`, `SLA_BREACH`, `ESCALATION`, `SLA_RESOLVED`
- **Workflows**: `WORKFLOW_PUBLISHED`, `WORKFLOW_UPDATED`, `WORKFLOW_ARCHIVED`, `WORKFLOW_EXECUTION_FAILED`
- **Organization & Users**: `USER_INVITED`, `USER_INVITATION_ACCEPTED`, `USER_ROLE_CHANGED`, `DEPARTMENT_ADDED`, `DEPARTMENT_REMOVED`, `SYSTEM_ALERT`

## 2. Email Delivery & Retry Mechanism
- Emails are never sent synchronously inside request/approval transactions. Instead, `EmailDeliveryService` persists an `EmailDeliveryJob` row (`PENDING`) with a unique `dedup_key`.
- `EmailTemplateService` renders responsive, branded HTML and plain-text emails for invitations, task assignments, status updates, rejections, corrections requested, SLA warnings, and escalations.
- `EmailDeliveryScheduler` polls due jobs (`PENDING` or `RETRYING` with `next_retry_at <= now`) and sends them via `JavaMailSender`.
- Failed sends increment `retry_count`, store a sanitized `last_error`, and schedule exponential/linear backoff (`retry_delay_seconds * retry_count`) until `max_retries` is reached, after which the job moves to `FAILED`.
- **Development Mode (`MAIL_ENABLED=false`)**: When disabled, jobs remain `PENDING` and are never falsely marked `SENT`. In-app notifications and all workflow operations continue working normally.

### Environment Variables
```env
MAIL_ENABLED=false
MAIL_HOST=smtp.example.com
MAIL_PORT=587
MAIL_USERNAME=replace_with_smtp_username
MAIL_PASSWORD=replace_with_smtp_password
MAIL_FROM=noreply@flowforge.local
MAIL_TLS_ENABLED=true
MAIL_MAX_RETRIES=3
MAIL_RETRY_DELAY_SECONDS=60
```

## 3. Centralized Audit Trail & Integrity
- `AuditService` records append-only `audit_logs` entries across authentication (`LOGIN_SUCCESS`, `LOGIN_FAILURE`, `LOGOUT`, `UNAUTHORIZED_ACCESS`), user/department/organization management, workflow lifecycle, request actions, approval decisions, and SLA/escalation events.
- **No Cascading Deletes**: `audit_logs` has no foreign key cascades to `users` or `departments`, preserving historical records when users or entities are deactivated.
- **Secret Redaction**: `AuditService.sanitizeSensitiveText` redacts password/token/secret/API key patterns before persistence and CSV export.
- **Hash-Chain Integrity**: Each record computes a per-organization `sequence_number`, `previous_hash`, and SHA-256 `record_hash`. Administrators can verify the chain via `GET /api/v1/audit-logs/verify-integrity`.
  - *Limitation*: Application-level hash chaining detects accidental or direct row tampering in the database, but is not a substitute for external WORM/immutable log shipping or hardware-backed signing if a database administrator has full root access.
- **CSV Export**: `GET /api/v1/audit-logs/export` streams filtered rows directly to the HTTP response without buffering large datasets in memory, and neutralizes CSV formula injection (`=`, `+`, `-`, `@`, tab, CR).

## 4. Database Migrations
- `V9__phase10_notifications_and_email.sql`: `notifications`, `notification_preferences`, `email_delivery_jobs`
- `V10__phase10_audit_logs.sql`: `audit_logs`

## 5. REST APIs Added
- **Notifications**:
  - `GET /api/v1/notifications`
  - `GET /api/v1/notifications/unread-count`
  - `GET /api/v1/notifications/{id}`
  - `PATCH /api/v1/notifications/{id}/read`
  - `PATCH /api/v1/notifications/{id}/unread`
  - `PATCH /api/v1/notifications/read-all`
  - `DELETE /api/v1/notifications/{id}`
- **Notification Preferences**:
  - `GET /api/v1/notification-preferences`
  - `PUT /api/v1/notification-preferences`
- **Email Delivery (ADMIN only)**:
  - `GET /api/v1/email-delivery/status`
  - `GET /api/v1/email-delivery/failed`
  - `POST /api/v1/email-delivery/{id}/retry`
- **Audit Logs (ADMIN only)**:
  - `GET /api/v1/audit-logs`
  - `GET /api/v1/audit-logs/{id}`
  - `GET /api/v1/audit-logs/statistics`
  - `GET /api/v1/audit-logs/verify-integrity`
  - `GET /api/v1/audit-logs/export`

## 6. Frontend Pages & Components
- Topbar live notification bell with unread count badge, dropdown, mark-all-read, and click-to-navigate (`frontend/assets/js/shell.js`)
- Notification Center (`frontend/pages/notifications.html`, `frontend/assets/js/pages/notifications.js`)
- Notification Settings & Admin Email Queue (`frontend/pages/notification-settings.html`, `frontend/assets/js/pages/notification-settings.js`)
- Admin Audit Logs Dashboard (`frontend/pages/audit-logs.html`, `frontend/assets/js/pages/audit-logs.js`)
