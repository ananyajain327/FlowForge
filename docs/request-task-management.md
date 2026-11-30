# FlowForge — Request Management & Task Inbox (Phase 7)

Phase 7 layers **Request Management**, **Request Drafts**, **Task Generation & Assignment**, **Task Inbox**, **Comments & Activity**, and **Live Dashboard Aggregation** on top of the Phase 6 Workflow Execution Engine.

---

## 1. Request Lifecycle & Drafts

| Status | Meaning |
|---|---|
| `DRAFT` | Saved incomplete request; editable and deletable by the requester; does not start a workflow instance |
| `SUBMITTED` | Validated against the published workflow form schema and handed to the execution engine |
| `IN_PROGRESS` | Workflow instance is actively executing |
| `WAITING_FOR_APPROVAL` | Execution paused at an `APPROVAL` step with one or more open tasks |
| `APPROVED` / `REJECTED` | Terminal decision outcomes (connected in Phase 8) |
| `COMPLETED` | Workflow reached an `END` step |
| `CANCELLED` | Cancelled by requester or admin; cancels the linked workflow instance and all open tasks |

### Concurrency-Safe Request & Task Numbers
`SequenceGeneratorService` uses the `flow_sequences` table (`(organization_id, seq_type, seq_year)`) with `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) to generate unique sequential identifiers (`FF-2026-00001`, `TSK-2026-00001`) without race conditions.

---

## 2. Task Lifecycle & Assignment Rules

Tasks (`tasks` table) are created automatically via `TaskEngineListener` whenever the Phase 6 `StepExecutor` emits `ApprovalStepReachedEvent`:

- **Duplicate Prevention**: `WorkflowTaskRepository.existsByWorkflowInstanceIdAndWorkflowStepIdAndStatusIn(...)` ensures at most one open task set per step per instance.
- **Assignee Resolution** (`TaskAssignmentResolver`):
  - `USER`: Validates same organization and `active == true`.
  - `ROLE`: Creates a logical unassigned task (`assigned_user_id = NULL`, `assigned_role_id` set) visible only to eligible role members.
  - `DEPARTMENT_MANAGER`: Assigns directly to the request department's active manager, or falls back to department-scoped `MANAGER` role.
  - `REQUESTER`: Assigns to the instance initiator.
- **Priority**: Configured via `step.configJson.priority` (`LOW`, `NORMAL`, `HIGH`, `URGENT`; defaults to `NORMAL`).
- **Task Actions in Phase 7**: `CLAIM`, `ASSIGN`/`REASSIGN` (active org users only), `RELEASE` (back to role queue), and `PENDING` <-> `IN_PROGRESS` status updates. Approval decisions (`APPROVED` / `REJECTED` / `CHANGES_REQUESTED`) are reserved for Phase 8.

---

## 3. REST APIs

### Requests (`/api/v1/requests`)
- `POST /api/v1/requests` — Create draft or submit immediately
- `GET /api/v1/requests` — Search & filter (`status`, `workflowId`, `departmentId`, `requesterId`, `fromDate`, `toDate`, `search`)
- `GET /api/v1/requests/stats` — Aggregated counts (`orgWide=true|false`)
- `GET /api/v1/requests/{id}` — Full request detail, form data, linked tasks, timeline, activity, comments
- `PUT /api/v1/requests/{id}` — Edit `DRAFT`
- `DELETE /api/v1/requests/{id}` — Delete `DRAFT`
- `POST /api/v1/requests/{id}/submit` — Validate & submit `DRAFT`
- `POST /api/v1/requests/{id}/cancel` — Cancel request + linked instance + open tasks
- `POST /api/v1/requests/{id}/comments` & `PUT /api/v1/requests/{id}/comments/{commentId}` (author-only edit)

### Tasks (`/api/v1/tasks`)
- `GET /api/v1/tasks/my-inbox` — Assigned + eligible unassigned role tasks (`mode=ASSIGNED|UNASSIGNED|OVERDUE|COMPLETED`)
- `GET /api/v1/tasks` — Org-scoped for `ADMIN`/`MANAGER`; eligible scope for others
- `GET /api/v1/tasks/stats` — Aggregated inbox & priority/overdue counts
- `GET /api/v1/tasks/{id}` — Task detail + request form data + assignment & activity history + comments
- `PATCH /api/v1/tasks/{id}/assign` — `CLAIM`, `ASSIGN`, `REASSIGN`, `RELEASE`
- `PATCH /api/v1/tasks/{id}/status` — `PENDING` <-> `IN_PROGRESS`
- `GET /api/v1/tasks/{id}/history` — Chronological task activity
- `POST /api/v1/tasks/{id}/comments` & `PUT /api/v1/tasks/{id}/comments/{commentId}` (author-only edit)

---

## 4. Database Schema (`V6__phase7_requests_and_tasks.sql`)

Tables added: `flow_sequences`, `requests`, `tasks`, `task_assignments`, `request_comments`, `task_comments`, `request_activity`, `task_activity`.

---

## 5. Known Phase 7 Scope Boundaries

- Approval decisions (`APPROVED`, `REJECTED`, `CHANGES_REQUESTED`), multi-approver policies (`ALL_APPROVERS`), and automatic advancement past `APPROVAL` steps are implemented in **Phase 8**.
- Scheduled SLA reminders/breaches are implemented in **Phase 9**.
- File attachments are stored as field metadata; binary object storage attaches in a later phase.
