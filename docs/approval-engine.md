# FlowForge — Approval Engine & Decision Processing (Phase 8)

Phase 8 implements the **Approval Engine**, **Configurable Approval Policies**, **Delegation**, **Send-Back & Resubmission**, **Request Information**, and **Controlled Workflow Advancement** integrated with Phases 6 and 7.

---

## 1. Approval Actions & State Transitions

| Action | Endpoint | Effect |
|---|---|---|
| `APPROVE` | `POST /api/v1/tasks/{taskId}/approve` | Marks task `COMPLETED`, creates immutable `ApprovalRecord(APPROVED)`, evaluates policy; advances workflow via `WorkflowExecutionService.advanceAfterApproval(...)` when satisfied |
| `REJECT` | `POST /api/v1/tasks/{taskId}/reject` | Requires `reason`; marks task `COMPLETED`, cancels sibling open tasks, marks `WorkflowInstance` & `ServiceRequest` `REJECTED` |
| `SEND_BACK` | `POST /api/v1/tasks/{taskId}/send-back` | Requires `reason`; snapshots current form data into `request_revisions`, cancels open tasks, sets `ServiceRequest.status = CHANGES_REQUESTED` |
| `DELEGATE` | `POST /api/v1/tasks/{taskId}/delegate` | Validates `allowReassignment`, same org, active user, role eligibility, no self-delegation, no delegation loops; records `approval_delegations` + `ApprovalRecord(DELEGATED)` |
| `REQUEST_INFORMATION` | `POST /api/v1/tasks/{taskId}/request-information` | Requires `reason`; pauses policy execution (`PAUSED_FOR_INFO`), sets `ServiceRequest.status = INFORMATION_REQUESTED`, creates an `ACTION_REQUIRED` task for the requester |
| `RESUBMIT` | `POST /api/v1/requests/{requestId}/resubmit` | Validates updated form data against published schema, saves `RequestRevision`, completes open `ACTION_REQUIRED` task, and resumes `WAITING_FOR_APPROVAL` |

---

## 2. Approval Policies (`ApprovalPolicy`)

- **`ANY_ONE`**: Satisfied when any one eligible approver approves; remaining sibling tasks are cancelled.
- **`ALL_APPROVERS` / `PARALLEL`**: Spawns one task per configured approver simultaneously; satisfied only when `approvedCount >= requiredCount`. Any rejection terminates the step as `REJECTED`.
- **`SEQUENTIAL`**: Spawns tasks one approver at a time in configured order (`currentSequenceIndex`); advances to the next approver after each approval until all have approved.

---

## 3. Security & Immutability

- `approvals` records are strictly append-only; duplicate terminal decisions (`APPROVED`, `REJECTED`, `SENT_BACK`) on the same task are rejected (`400`/`409`).
- `allowSelfApproval: false` in step `configJson` blocks the requester from approving their own request (`403 Forbidden`).
- `internalOnly: true` approval comments are filtered out when pure `REQUESTER` users query `/api/v1/requests/{requestId}/approval-history`.

---

## 4. Database Schema (`V7__phase8_approval_engine.sql`)

Tables added: `approvals`, `approval_delegations`, `approval_policy_executions`, `request_revisions`.

---

## 5. Known Phase 8 Scope Boundaries

- Scheduled SLA reminders, breach detection, and automatic escalation belong to **Phase 9**.
- Email and in-app notification delivery belong to **Phase 10**.
