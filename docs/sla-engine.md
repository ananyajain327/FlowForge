# FlowForge — SLA Management & Automated Escalation Engine (Phase 9)

Phase 9 provides database-backed **SLA Policy Configuration**, **Task SLA Lifecycle Tracking**, **Pause/Resume on Information Requests**, **Automated Spring Scheduler Monitoring**, **Multi-Level Escalations**, and **Live SLA Dashboard Analytics**.

---

## 1. SLA Lifecycle

1. **Task Created (`STARTED`)**: `SlaLifecycleService.startSlaForTask(task)` resolves the most specific active `SlaPolicy` (Step-level -> Workflow-level -> `step.approvalDeadlineHours` fallback), applies any priority duration override (`priorityDurations`), computes `dueAt` and `warningAt` (`warningThresholdPercent`), and syncs `task.dueAt`.
2. **Task Reassigned / Delegated**: Updates `assignedUser` on `SlaTrackingRecord` **without** resetting `startedAt` or `dueAt`.
3. **Pause (`PAUSED`) / Resume (`RESUMED`)**:
   - Triggered automatically when an approver calls `REQUEST_INFORMATION` (`pausedAt = now`).
   - Resumed on requester `resubmitRequest`: adds paused duration to `totalPausedSeconds` and shifts `dueAt` and `warningAt` forward by the paused duration.
4. **Task Completed (`COMPLETED`)**: Stops SLA tracking, computes `actualDurationSeconds = elapsed - totalPausedSeconds`, and sets `withinSla = !completedAt.isAfter(dueAt)`.
5. **Task Cancelled (`CANCELLED`)**: Stops SLA tracking and marks status `CANCELLED`.

---

## 2. Automated Monitoring & Escalation Engine

`SlaMonitoringScheduler` runs on a configurable fixed delay:
- `SLA_SCHEDULER_ENABLED` (default `true`; `false` in `test` profile so integration tests invoke `SlaMonitoringService.runMonitoringCycle()` deterministically)
- `SLA_MONITOR_INTERVAL_MS` (default `60000` ms)

Each monitorable record (`ACTIVE`, `WARNING`, `OVERDUE`) is processed in an isolated transaction with `@Version` optimistic locking:
- Transitions `ACTIVE` -> `WARNING` when `now >= warningAt` (logs `WARNING` event once).
- Transitions to `OVERDUE` when `now >= dueAt` (logs `BREACHED` event once).
- Evaluates `SlaEscalationRule`s in ascending `escalationLevel` order up to `maxEscalationLevel`:
  - Resolves `ASSIGNED_MANAGER`, `DEPARTMENT_HEAD`, `SPECIFIC_USER`, or `WORKFLOW_ADMIN`.
  - Enforces uniqueness at DB level via `UNIQUE (sla_record_id, escalation_level)` (`escalations` table).
  - Optionally reassigns task if `reassignTask = true` while preserving original `task_assignments` history.
  - Never auto-approves or auto-rejects requests.

---

## 3. REST APIs

- **Policies (`/api/v1/sla/policies`)**: `GET`, `GET /{id}`, `POST`, `PUT /{id}`, `PATCH /{id}/status`, `DELETE /{id}`
- **Monitoring (`/api/v1/sla`)**: `GET /dashboard`, `GET /active`, `GET /overdue`, `GET /warnings`, `GET /tasks/{taskId}`, `GET /tasks/{taskId}/history`, `GET /tasks/{taskId}/escalations`
- **Escalations (`/api/v1/escalations`)**: `GET /`, `GET /history`, `GET /{id}`

---

## 4. Database Schema (`V8__phase9_sla_and_escalations.sql`)

Tables added: `sla_policies`, `sla_escalation_rules`, `sla_tracking_records`, `sla_events`, `escalations`.
