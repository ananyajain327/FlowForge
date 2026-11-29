# FlowForge System Architecture

## 1. Architectural Style: Modular Monolith

FlowForge uses a **Modular Monolith** architecture:
- One deployable Spring Boot backend (`backend/`)
- One static multi-page web frontend (`frontend/`)
- One relational MySQL 8 database

Instead of splitting into microservices prematurely, domain boundaries are enforced cleanly through **Java packages** inside `com.flowforge`.

---

## 2. Layered Backend Pattern

Every backend module follows four strict layers:

```text
HTTP Request (JSON + JWT)
        │
        ▼
1. Controller   (com.flowforge.<module>.controller)
   - Maps URLs (@RestController, @GetMapping, @PostMapping)
   - Validates request DTOs (@Valid)
   - Checks role permissions (@PreAuthorize)
   - Never contains business logic or SQL
        │
        ▼
2. Service      (com.flowforge.<module>.service)
   - Enforces business rules and tenant (organization_id) isolation
   - Coordinates multi-step operations inside @Transactional
   - Calls repositories and other services
        │
        ▼
3. Repository   (com.flowforge.<module>.repository)
   - Spring Data JPA interfaces (JpaRepository<Entity, Long>)
   - Uses safe parameterized queries (no SQL injection)
        │
        ▼
4. Database     (MySQL 8 + Flyway)
   - Persistent relational storage
```

### Why DTOs Instead of Exposing Entities?
Database `@Entity` classes represent tables and relationships (including sensitive columns like `passwordHash` or lazy Hibernate proxies). **DTOs (Data Transfer Objects)** are plain Java objects/records specifically shaped for API inputs and outputs, preventing accidental data leaks and keeping API contracts stable even when tables evolve.

---

## 3. Backend Package Structure (`com.flowforge`)

| Package | Responsibility |
|---|---|
| `auth` | Registration, login, JWT issuance, password reset |
| `user` | User profiles, activation/deactivation, role assignment |
| `organization` | Organization onboarding, settings, tenant isolation root |
| `department` | Department creation, updates, manager mapping |
| `workflow` | Workflow metadata, versioning (`DRAFT`/`PUBLISHED`/`ARCHIVED`), steps, transitions, dynamic forms |
| `workflowengine` | Reusable state machine: start instance, evaluate conditions, advance steps, prevent invalid transitions |
| `request` | Request submission, unique `REQ-YYYY-NNNN` codes, form responses, attachments, cancellation |
| `task` | Task creation, inbox queries (pending/completed/overdue), assignment & reassignment |
| `approval` | Approve, reject, request changes, approval history & duplicate-action protection |
| `sla` | SLA policy configuration, Spring Scheduler checks, idempotent reminders & escalations |
| `notification` | In-app notifications, unread counters, email dispatch via Spring Mail |
| `audit` | Immutable event history (later tamper-evident SHA-256 hash chaining) |
| `analytics` | Aggregated metrics, SLA compliance, turnaround times, approver workload |
| `ai` | Replaceable `AiProvider` abstraction, prompt-to-workflow draft JSON, strict backend validation |
| `security` | Spring Security filter chain, JWT validation filter, `UserPrincipal`, BCrypt encoder |
| `config` | CORS, OpenAPI/Swagger, Jackson, Scheduler, Async configuration |
| `common` | Standard `ApiResponse<T>`, `GlobalExceptionHandler`, custom exceptions, pagination helpers |

---

## 4. Workflow Engine Execution Concept

1. An Admin builds and **publishes** a `WorkflowVersion` (making that version immutable so active requests never break if the admin edits a new draft later).
2. A Requester submits a request; the engine creates a `WorkflowInstance` pinned to that published `WorkflowVersion`, starting at the `START` step.
3. The engine resolves outgoing transitions from the current step, evaluates conditions if reaching a `CONDITION` step, dispatches notifications at `NOTIFICATION` steps, and creates `Task` records when reaching an `APPROVAL` step.
4. When an Approver submits a decision (`APPROVED`, `REJECTED`, or `CHANGES_REQUESTED`), optimistic locking (`@Version`) ensures two simultaneous clicks cannot double-advance the workflow.
5. Every transition and decision emits `AuditEvent` and `Notification` records cleanly.

---

## 5. AI Integration Guardrails

- **Backend-only**: Browser clients never talk directly to an LLM API and never receive API keys.
- **Replaceable Provider**: `AiProvider` interface separates prompt/response logic from specific vendor HTTP clients.
- **Human-in-the-loop**: AI generates a structured JSON workflow preview validated on the backend and saved only as `DRAFT`. An Admin must review and explicitly publish it.
- **Zero Direct Execution**: AI never writes/runs SQL, never alters permissions, and never approves or rejects requests.
