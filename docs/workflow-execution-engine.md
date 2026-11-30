# FlowForge — Workflow Execution Engine (Phase 6)

The Workflow Execution Engine converts published Phase 5 workflow configurations into live, trackable `WorkflowInstance` executions using a deterministic, pure-Java state machine.

---

## 1. Architecture

All execution engine components live in `com.flowforge.workflowengine` inside the FlowForge modular monolith:

- `controller/WorkflowInstanceController`: REST endpoints under `/api/v1/workflow-instances` and `/api/v1/workflows/{workflowId}/instances`
- `service/WorkflowExecutionService`: Transactional orchestration, tenant isolation, version pinning, idempotency, cancellation
- `engine/StepExecutor`: State-machine step dispatcher (`START`, `CONDITION`, `APPROVAL`, `END`) with max auto-transition loop protection (`flowforge.engine.max-auto-transitions`, default `20`)
- `transition/TransitionResolver`: Evaluates outgoing transitions in `priorityOrder` (`NEXT`, `CONDITION_TRUE`, `CONDITION_FALSE`, `DEFAULT`)
- `condition/ConditionEvaluator`: Pure-Java, type-safe evaluator for structured `ConditionGroupDto` (`AND`/`OR` + 9 operators). Zero scripting, zero SQL, zero `eval`.
- `execution/FormDataValidator`: Validates submitted form responses against the published `WorkflowFormField` schema (required fields + type checks)
- `entity/`: `WorkflowInstance` (`@Version` optimistic locking), `WorkflowInstanceData`, `WorkflowExecutionEvent`

---

## 2. State Machine & Instance Lifecycle

```mermaid
stateDiagram-v2
    [*] --> RUNNING: startWorkflow()
    RUNNING --> WAITING_FOR_APPROVAL: Enter APPROVAL step
    RUNNING --> COMPLETED: Enter END step
    RUNNING --> FAILED: Invalid transition / Max transitions exceeded
    WAITING_FOR_APPROVAL --> CANCELLED: cancelWorkflow()
    RUNNING --> CANCELLED: cancelWorkflow()
    COMPLETED --> [*]
    CANCELLED --> [*]
    FAILED --> [*]
```

---

## 3. Supported Step Execution Semantics

| Step Type | Behaviour |
|---|---|
| `START` | Records `STEP_ENTERED`, resolves next transition, advances immediately |
| `CONDITION` | Evaluates `ConditionGroupDto` against submitted form data, selects `CONDITION_TRUE` or `CONDITION_FALSE`/`DEFAULT`, advances |
| `APPROVAL` | Pauses execution, sets status to `WAITING_FOR_APPROVAL`, records `APPROVAL_REQUIRED` (approval processing is Phase 8) |
| `END` | Sets status to `COMPLETED`, records `completedAt` and `WORKFLOW_COMPLETED` |

---

## 4. Condition Evaluation Operators

All comparisons are type-safe and pure-Java:

- `EQUALS`, `NOT_EQUALS`
- `GREATER_THAN`, `LESS_THAN`, `GREATER_THAN_OR_EQUAL`, `LESS_THAN_OR_EQUAL`
- `CONTAINS`
- `IS_EMPTY`, `IS_NOT_EMPTY`

Supported field types: `NUMBER`, `TEXT`, `DROPDOWN`, `BOOLEAN`, `DATE` (ISO `YYYY-MM-DD`).

---

## 5. Concurrency, Idempotency & Safety

- **Version Immutability**: Each `WorkflowInstance` pins the exact published `WorkflowVersion` at start time. Subsequent edits or v2 publishes do not affect in-flight instances.
- **Optimistic Locking**: `WorkflowInstance` uses `@Version` (`version` column) to prevent concurrent double-advance races.
- **Idempotency**: Optional `idempotencyKey` on `StartWorkflowRequest` is enforced by a unique constraint (`uq_wi_idempotency_key`), returning `409 Conflict` on duplicate submissions.
- **Loop Protection**: `StepExecutor` caps automatic transitions per run at `flowforge.engine.max-auto-transitions` (default `20`), recording `WORKFLOW_FAILED` and returning `422 Unprocessable Entity` (`MAX_TRANSITIONS_EXCEEDED`) if exceeded.
- **Tenant Isolation**: Every query scopes by `organizationId` from `CustomUserDetails`.

---

## 6. REST API Endpoints

| Method | Endpoint | Roles | Purpose |
|---|---|---|---|
| `POST` | `/api/v1/workflow-instances` | All authenticated | Start a published workflow |
| `GET` | `/api/v1/workflow-instances` | All authenticated | List org instances (filter by `status`, `workflowId`, `initiatedBy`) |
| `GET` | `/api/v1/workflow-instances/{id}` | All authenticated | Get instance details + submitted form data |
| `GET` | `/api/v1/workflow-instances/{id}/history` | All authenticated | Chronological execution event timeline |
| `GET` | `/api/v1/workflow-instances/{id}/current-step` | All authenticated | Current step metadata |
| `POST` | `/api/v1/workflow-instances/{id}/cancel` | Initiator or `ADMIN` | Cancel `RUNNING` or `WAITING_FOR_APPROVAL` instance |
| `GET` | `/api/v1/workflows/{workflowId}/instances` | `ADMIN`, `MANAGER` | List all instances for a workflow |

---

## 7. Database Schema (`V5__phase6_workflow_execution_engine.sql`)

- `workflow_instances`: Instance state, pinned `workflow_version_id`, `current_step_id`, `idempotency_key`, `version`
- `workflow_instance_data`: Per-field key/value form responses (`UNIQUE (instance_id, field_key)`)
- `workflow_execution_events`: Append-only chronological execution audit trail

---

## 8. Known Phase 6 Scope Boundaries

- `APPROVAL` steps pause at `WAITING_FOR_APPROVAL`; approver task inbox, decisions, and SLA timers are implemented in Phases 7–9.
