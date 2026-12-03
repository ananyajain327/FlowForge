# FlowForge — Technical Interview Preparation Guide

## 1. Two-Minute Project Pitch

> "FlowForge is a full-stack, multi-tenant workflow automation and SLA management platform I built using **Java 21, Spring Boot 3, MySQL 8, Flyway, and Vanilla JavaScript with Bootstrap 5**. Organizations—like colleges, offices, and startups—often handle approvals like leave requests, expense reimbursements, or IT tickets over scattered emails and spreadsheets, which leads to missed deadlines and zero audit visibility.
>
> In FlowForge, administrators visually design reusable workflows with conditional branching, dynamic forms, and SLA policies. Requesters submit requests against published immutable workflow versions; an execution engine routes tasks to approvers supporting `ANY_ONE`, `ALL_APPROVERS`, `SEQUENTIAL`, and `PARALLEL` approval policies, plus send-back and delegation. Background schedulers monitor SLAs for warnings, breaches, and multi-level escalations. Every action emits event-driven in-app/email notifications and writes to a per-organization SHA-256 hash-chained audit log, feeding an executive analytics dashboard and a provider-agnostic AI Workflow Copilot that generates validated workflow drafts without ever auto-publishing or bypassing human approvals."

---

## 2. Five-Minute Detailed Walkthrough

1. **Problem & Architecture (45s)**: Modular monolith in Spring Boot (`com.flowforge.*`) backed by MySQL 8 with Flyway (`V1`–`V12`) and a decoupled HTML/JS/Bootstrap frontend communicating via JSON REST APIs under `/api/v1/*`.
2. **Security & Multi-Tenancy (60s)**: Stateless JWT (`jjwt`, HMAC-SHA256) with server-side `jti` revocation on logout (`revoked_tokens`), `BCrypt` password hashing, sliding-window `AuthRateLimiter` against brute-force attacks, `@PreAuthorize` RBAC (`ADMIN`, `MANAGER`, `APPROVER`, `REQUESTER`), and strict `organization_id` tenant scoping at the repository/service layer.
3. **Workflow Builder & Execution Engine (75s)**: Workflows store `WorkflowVersion` snapshots so in-flight requests are unaffected by draft edits. The engine evaluates structured `ConditionGroupDto` rules (`EQUALS`, `GREATER_THAN`, `CONTAINS`, etc.) safely without `eval()` and enforces a max-transition guard against infinite loops.
4. **Approval Engine, SLA & Reliability (60s)**: `ApprovalService` handles `ANY_ONE`, `ALL_APPROVERS`, `SEQUENTIAL`, `PARALLEL`, send-back revisions, info requests, and delegation. `SlaMonitoringService` runs on a Spring Scheduler to pause/resume SLAs during send-back, detect warnings/breaches, and trigger deduplicated multi-level escalations.
5. **Audit, Analytics, AI Copilot & Docker (60s)**: `AuditService` maintains per-org SHA-256 hash chains (`previous_hash`, `entry_hash`) and CSV formula-injection-safe exports. `AnalyticsService` runs JPQL/SQL aggregations across 12 KPIs, funnel, and bottlenecks. `AiCopilotController` integrates Gemini/OpenAI/Mock behind `AiSecurityGuard` (prompt-injection & secret redaction) and `AiWorkflowValidationService`. Everything packages into `docker-compose.yml` (`mysql:8.4` + multi-stage `backend` + Nginx `frontend`).

---

## 3. Core Architecture & Design Explanations

- **Frontend–Backend Communication**: Static HTML/JS pages call `window.FlowApi` (`frontend/assets/js/api.js`), attaching `Authorization: Bearer <token>` from `FlowAuth`. `config.js` resolves `/api/v1` behind Nginx in Docker/production or `http://localhost:8080/api/v1` in local dev.
- **Database Design**: Relational MySQL 8 schema managed by Flyway `V1`–`V12` (`organizations`, `departments`, `users`, `roles`, `workflows`, `workflow_versions`, `workflow_steps`, `workflow_transitions`, `workflow_instances`, `requests`, `tasks`, `approval_records`, `sla_policies`, `sla_tracking_records`, `notifications`, `email_delivery_jobs`, `audit_logs`, `ai_conversations`, `ai_messages`, `ai_usage_logs`).
- **Why Modular Monolith Instead of Microservices?**: Avoids distributed transaction complexity, network latency, and operational overhead for a single team while keeping clear package boundaries (`auth`, `workflow`, `workflowengine`, `request`, `task`, `approval`, `sla`, `notification`, `audit`, `analytics`, `ai`).

---

## 4. 30 Technical Interview Questions & Answers

1. **Why did you choose a modular monolith over microservices?**
   Clean domain boundaries in one Spring Boot deployable give ACID transactions across workflow transitions, tasks, and audit logs without distributed saga overhead.
2. **How does Flyway help in FlowForge?**
   Flyway (`V1`–`V12`) versions every DDL change deterministically while Hibernate runs in `ddl-auto=validate`, preventing accidental schema drift or destructive auto-DDL in production.
3. **How is JWT authentication implemented?**
   `JwtService` signs HMAC-SHA256 tokens containing `sub` (email), `uid`, `orgId`, `roles`, `jti`, `iat`, and `exp`. `JwtAuthenticationFilter` validates signature, expiration, `revoked_tokens`, and user/organization active flags on every request.
4. **How do you support JWT logout if JWT is stateless?**
   `POST /api/v1/auth/logout` persists the token's `jti` and expiry in `revoked_tokens`, and `JwtAuthenticationFilter` rejects any token whose `jti` exists in that table.
5. **How do you prevent brute-force login attacks?**
   `AuthRateLimiter` applies a sliding-window per-`(action, IP, identifier)` limit on `/auth/login`, `/auth/register`, and `/invitations/accept`, returning HTTP `429 RATE_LIMIT_EXCEEDED`.
6. **How is RBAC enforced?**
   `@EnableMethodSecurity` with `@PreAuthorize` on controller methods (`ADMIN`, `MANAGER`, `APPROVER`, `REQUESTER`), backed by service-level checks (e.g., blocking self-role changes and self-deactivation).
7. **How is multi-tenant isolation enforced?**
   Every tenant-scoped entity has `organization_id`, and repositories/services filter by `principal.getOrganizationId()` from the verified JWT—never trusting an org ID from the client body/URL alone.
8. **What happens if an admin edits a workflow while requests are already running?**
   Active requests are pinned to an immutable published `WorkflowVersion` snapshot; edits create/update a `DRAFT` version without disrupting in-flight instances.
9. **How do conditional branches work safely without `eval()`?**
   `ConditionGroupDto` stores structured rules (`fieldKey`, `fieldType`, `operator`, `value`). The execution engine evaluates them in Java using type-safe operators (`EQUALS`, `GREATER_THAN`, `CONTAINS`, etc.).
10. **How do you prevent infinite loops in custom workflows?**
    `WorkflowValidationService` checks graph reachability at publish time, and the execution engine enforces a maximum transition limit (`MaxTransitionsExceededException`) at runtime.
11. **What approval policies does FlowForge support?**
    `ANY_ONE`, `ALL_APPROVERS`, `SEQUENTIAL`, and `PARALLEL`, plus `send-back` (requesting revisions), `request-information`, and `delegate`.
12. **How does request numbering avoid duplicates under concurrency?**
    Sequential request numbering uses transactional/database-safe generation per organization so concurrent submissions do not collide.
13. **How does `SlaMonitoringService` avoid duplicate escalations or notifications?**
    Escalation records and notification/email dispatch use deduplication keys (`dedupKey`) and status guards (`COMPLETED`/`CANCELLED` tasks are skipped).
14. **How does SLA pause/resume work?**
    When an approver sends a request back for changes, the SLA clock pauses (`PAUSED`) and resumes when the requester resubmits, so requester wait time doesn't unfairly count against approvers.
15. **How are email failures handled so they don't break approvals?**
    Notifications listen to Spring application events and enqueue `EmailDeliveryJob` rows; `EmailDeliveryService` retries with bounded backoff (`maxRetries`) independently of the main transaction.
16. **How do you prevent email header injection?**
    `EmailDeliveryService` rejects recipient addresses containing `\r` or `\n` and strips CR/LF characters from email subjects before queuing and before `MimeMessageHelper` dispatch.
17. **What makes the Audit Log trustworthy?**
    `AuditService` is append-only (no update/delete APIs) and computes a per-organization SHA-256 hash chain (`previous_hash` -> `entry_hash`), verifiable via `/api/v1/audit-logs/verify-integrity`.
18. **What is CSV formula injection and how did you prevent it?**
    Spreadsheet apps execute cells starting with `=`, `+`, `-`, `@`, `\t`, or `\r`. Both `AnalyticsService` and `AuditService` prefix/neutralize dangerous leading characters in `csvCell`.
19. **How did you avoid N+1 or memory-heavy analytics?**
    `AnalyticsService` pushes counts, averages, and time-series grouping into parameterized JPA/JPQL aggregation queries supported by `V11` composite indexes, instead of loading all rows into Java memory.
20. **How is pagination secured against abuse?**
    `PaginationUtils` clamps `size` (`MAX_PAGE_SIZE = 100`), prevents negative pages, and maps `sortBy` through an explicit per-controller allowlist.
21. **How does the AI Workflow Copilot stay safe?**
    `AiSecurityGuard` blocks prompt-injection phrases and redacts secrets; `AiWorkflowValidationService` validates strict JSON schemas and rejects `<script>`/SQL-like payloads; AI never auto-publishes workflows or approves tasks.
22. **How can you switch AI providers without rewriting services?**
    Services call `AiProviderRouter`, which delegates to `AiProviderClient` implementations (`GeminiAiProviderClient`, `OpenAiProviderClient`, `MockAiProviderClient`) selected via `AI_PROVIDER`.
23. **How do you test AI features without a paid API key in CI?**
    In `application-test.properties`, `flowforge.ai.provider=mock` routes to `MockAiProviderClient`, which returns deterministic structured responses clearly flagged `mockMode: true`.
24. **How do you prevent XSS in a Vanilla JS frontend?**
    Dynamic text rendered into HTML templates goes through `FlowUI.escapeHtml(...)` (330+ usages), `notifications.js` validates `actionUrl` schemes, and `SecurityConfig` + `nginx.conf` set `X-Content-Type-Options`, `X-Frame-Options`, and `CSP`.
25. **Why are JWTs stored in Web Storage (`sessionStorage`/`localStorage`) and what is the trade-off?**
    It enables a decoupled static frontend without sticky sessions, though it relies on strict XSS prevention (`escapeHtml` + CSP) since Web Storage is accessible to same-origin JS.
26. **Why did you set `spring.jpa.open-in-view=false`?**
    To keep database connections short-lived and ensure controllers/DTOs never trigger accidental lazy-loading queries during JSON serialization.
27. **How does `GlobalExceptionHandler` protect internal details?**
    It maps domain, validation, rate-limit (`429`), optimistic-lock (`409`), and unexpected (`500`) exceptions to uniform `ApiResponse` JSON without stack traces or SQL details, backed by `server.error.include-stacktrace=never`.
28. **How does Docker Compose ensure the backend doesn't crash before MySQL is ready?**
    `backend` uses `depends_on: mysql: condition: service_healthy` paired with a `mysqladmin ping` healthcheck.
29. **How does the frontend reach the backend in Docker without hardcoded URLs?**
    Nginx serves the frontend on port 80 and proxies `/api/` to `http://backend:8080/api/`, while `config.js` defaults to `/api/v1` when not on local dev port `5500`.
30. **What would you improve next for high-scale multi-node deployment?**
    Replace in-memory `AuthRateLimiter` and `AiRateLimiter` with Redis-backed rate limiting, add `Testcontainers` MySQL tests in CI, and store attachments in S3-compatible object storage.
