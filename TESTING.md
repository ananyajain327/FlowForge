# FlowForge — Testing & Quality Assurance Guide (Phase 13)

## 1. Test Architecture

FlowForge uses a layered automated testing setup:

- **Backend Integration & Security Tests (`backend/src/test/java/com/flowforge/**`)**:
  - Framework: **JUnit 5 + Spring Boot Test + MockMvc + Spring Security Test**.
  - Database: **In-memory H2 in MySQL compatibility mode** (`application-test.properties`), executing all **Flyway migrations (`V1`–`V12`)** and Hibernate `ddl-auto=validate` on startup so tests verify schema, JPA mappings, security filters, RBAC, tenant isolation, transactions, and API contracts without touching production MySQL.
  - External Providers: `flowforge.mail.enabled=false` and `flowforge.ai.provider=mock` ensure tests never depend on paid AI APIs or external SMTP servers.
- **Frontend Syntax & Integration Checks**:
  - `node --check` syntax validation on all JS modules (`frontend/assets/js/**/*.js`).
  - Manual/E2E browser verification checklist for responsive UI, charts, workflow builder, and notifications.

---

## 2. Running Automated Tests

### Backend Full Test Suite

```powershell
cd backend
.\mvnw.cmd clean test
```

Offline mode (when Maven dependencies are already cached):

```powershell
cd backend
.\mvnw.cmd clean test -o
```

Run a single test class (PowerShell):

```powershell
cd backend
.\mvnw.cmd test "-Dtest=Phase13SecurityHardeningIntegrationTest" -o
```

### Frontend JS Syntax Verification

```powershell
Get-ChildItem -Path frontend/assets/js -Recurse -Filter *.js | ForEach-Object { node --check $_.FullName }
```

---

## 3. Test Coverage by Phase & Module

| Test Class | Focus Area |
|---|---|
| `FlowForgeApplicationTests` | Spring context, Flyway `V1`–`V12`, `/api/v1/health` |
| `Phase3AuthRbacIntegrationTest` | Registration, login, JWT validation, JTI revocation, RBAC test endpoints |
| `Phase4OrgDeptUserInvitationIntegrationTest` | Organization, department, user management, invitations, tenant isolation |
| `WorkflowModuleIntegrationTest` | Workflow CRUD, validation, publishing, versioning, templates |
| `WorkflowExecutionIntegrationTest` | Execution engine state machine, condition routing, loop protection, cancellation |
| `Phase7RequestTaskIntegrationTest` | Request lifecycle, concurrency-safe numbering, task inbox, claiming, comments |
| `Phase8ApprovalEngineIntegrationTest` | `ANY_ONE`, `ALL_APPROVERS`, `SEQUENTIAL`, `PARALLEL`, send-back, delegation, info requests |
| `SlaAndEscalationIntegrationTest` | SLA policies, warning/breach detection, pause/resume, multi-level escalation |
| `Phase10NotificationsAndAuditIntegrationTest` | In-app notifications, preferences, SMTP retry queue, hash-chained audit logs & CSV export |
| `Phase11AnalyticsIntegrationTest` | 12 executive KPIs, funnel, bottlenecks, comparisons, CSV formula injection protection |
| `Phase12AiCopilotIntegrationTest` | AI workflow generation/modification/explanation, prompt injection guard, rate limiting, disabled mode, usage analytics |
| `Phase13SecurityHardeningIntegrationTest` | Security headers, JWT revocation, disabled accounts, auth brute-force rate limiting, RBAC matrix, cross-tenant IDOR protection, workflow double-approval guard, email header injection, pagination clamping |

---

## 4. Manual End-to-End & Responsive Checklist

1. **Authentication & Session**: Register -> Login -> Refresh page -> Logout -> Verify redirected to `login.html` and token revoked.
2. **Admin Governance**: Create department -> Invite user -> Accept invite -> Assign role -> Verify `REQUESTER` cannot open Admin pages or call admin APIs.
3. **Workflow & Requests**: Design workflow (or generate draft via AI Copilot) -> Validate -> Publish -> Submit request -> Approve/Reject/Send Back/Delegate -> Verify timeline & notifications.
4. **SLA, Audit & Analytics**: Trigger/inspect SLA monitor -> Verify Audit Logs + chain integrity -> Check Analytics charts & CSV export -> Test Ask AI about Analytics.
5. **Responsive Check**: Verify sidebar drawer, tables, modals, and charts on Desktop (`1440px`), Tablet (`768px`), and Mobile (`375px`).

---

## 5. Known Limitations

- Automated backend tests run against H2 in MySQL mode rather than a live MySQL 8 container (`Testcontainers` is not currently configured).
- Live Gemini/OpenAI HTTP calls and live SMTP dispatch require external credentials (`AI_API_KEY`, `MAIL_HOST`/`MAIL_USERNAME`/`MAIL_PASSWORD`) and are mocked/disabled in automated CI/test runs.
