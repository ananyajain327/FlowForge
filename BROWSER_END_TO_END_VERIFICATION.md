# FlowForge — Browser & End-to-End Functional Verification (F-11.5)

> **Document type:** End-to-end functional verification report (API + browser)
> **Date:** 2026-12-05
> **Scope:** F-11.5 — critical user journeys against a running prod-profile backend on MySQL 8.4.9 and the static frontend, plus regression fixes for defects confirmed at runtime
> **Method:** Isolated MySQL 8.4.9 instance + Spring Boot (prod profile) + static frontend server; API E2E harness (Python/urllib); browser E2E via Selenium 4.54.0 driving headless Chrome 158; backend JUnit suite; runtime log inspection. No production data or external accounts used.
> **Working tree:** Contains pre-existing uncommitted modifications (F-11.1 migration edits, F-11.3 Nginx/Compose edits, F-11.4 InvitationService/test edits). Nothing was staged, committed, or pushed.

## Legend (status vocabulary)

| Marker | Meaning |
|---|---|
| **VERIFIED (test/runtime)** | Confirmed by executing tests or against a running instance. |
| **FIXED (working tree, uncommitted)** | Defect confirmed at runtime and corrected in the working tree; covered by a regression test and/or re-run E2E. |
| **NOT VERIFIED / BLOCKED** | Could not be confirmed in this environment. |

---

## 1. Verdict

**E2E VERIFIED** for the critical flows listed below. Two latent, MySQL-only defects were discovered during verification and fixed (both were masked by the H2 test database). All suites are green after the fixes.

| Suite | Result |
|---|---|
| Backend unit/integration tests (H2) | **104 / 104 pass** (includes new audit regression test) |
| API E2E (MySQL 8.4.9, prod profile) | **57 / 57 pass** |
| Browser E2E (Selenium + headless Chrome) | **33 / 33 pass** |

---

## 2. Environment Under Test

| Component | Detail |
|---|---|
| Backend | Spring Boot, `SPRING_PROFILES_ACTIVE=prod`, `:8080`, `/api/v1` |
| Database | **MySQL 8.4.9** at `127.0.0.1:3307`, database `flowforge_e2e`, Flyway **V1–V14** applied cleanly |
| Frontend | Static site served at `http://127.0.0.1:5500` (API base resolves to `http://localhost:8080/api/v1`) |
| Java | OpenJDK 21.0.12 |
| Browser automation | Selenium **4.54.0**, **Chrome 158.0.8127.108** (headless, Selenium Manager-managed chromedriver) |
| Python | 3.13.17 |
| AI mode | `AI_PROVIDER=mock`, `AI_MOCK_ENABLED=true` (no external AI calls) |
| Docker / Nginx | **Not available** — no containerized/reverse-proxy runtime verification performed |

The isolated MySQL instance is disposable and separate from the Windows MySQL service on `3306`, which was not touched. Credentials were stored only in the OS temp directory and were never printed or committed.

---

## 3. Defects Found and Fixed

Both defects reproduced only against MySQL; H2 tolerated the underlying SQL/timestamp behavior.

### 3.1 F-11.5-01 — Audit hash chain reported false tampering on MySQL

| Field | Detail |
|---|---|
| **Severity** | MEDIUM (integrity/compliance feature reported `valid=false` on a healthy chain) |
| **Symptom** | `GET /api/v1/audit-logs/verify-integrity` returned `valid:false`, `brokenAtSequence:1`, "Record hash mismatch at sequence 1". |
| **Root cause** | `audit_logs.created_at` is `TIMESTAMP` (second precision; `V10__phase10_audit_logs.sql:29`), but the hash was computed over `Instant.now()` at nanosecond precision (`AuditService.computeHash`). After the DB round-trip the timestamp loses sub-second precision, so the recomputed hash never matched. |
| **Fix** | Truncate to seconds before hashing and before persistence: `AuditService.persistAudit` / `computeHash` and `AuditLog.prePersist`. |
| **Evidence after fix** | Fresh org chain verifies `valid:true` on MySQL; API E2E "audit chain integrity" passes. |
| **Operational note** | Rows written **before** the fix remain unverifiable (their stored value differs from the hashed value). The fix applies to records written after deployment; a fresh database/chain verifies fully. |

### 3.2 F-11.5-02 — Users list returned HTTP 500 on MySQL

| Field | Detail |
|---|---|
| **Severity** | MEDIUM (Users administration page failed to load) |
| **Symptom** | `GET /api/v1/users` (default sort `fullName`) → 500; frontend Users page showed "An unexpected internal error occurred". |
| **Root cause** | `UserRepository.findFilteredUserIds` used `SELECT DISTINCT u.id … ORDER BY <fullName>`. MySQL rejects ordering by a column not in the `DISTINCT` select list (`SQL Error 3065: Expression #1 of ORDER BY clause is not in SELECT list … incompatible with DISTINCT`). |
| **Fix** | Removed the role join and `DISTINCT`; role filtering now uses a correlated `EXISTS` subquery, so no duplicate rows are produced and `ORDER BY` is valid. Count query simplified to `COUNT(u.id)`. |
| **Evidence after fix** | `GET /users` with `sortBy=fullName`, `role` filter, and `search` all return 200 on MySQL; browser Users page renders rows; existing role/search/department filters remain covered by `Phase4OrgDeptUserInvitationIntegrationTest`. |

---

## 4. Coverage

### 4.1 API E2E (57 checks)
- Auth: first-admin bootstrap (secret), login, authenticated `/users/me`, re-login, logout, **revoked-token rejection (401)**, original token still valid.
- Registration creates a **separate tenant**; cross-org reads of department/user blocked (404/403).
- RBAC negatives: requester cannot create departments / read audit logs / access `/admin/test`; admin cannot change own roles; admin `/admin/test` allowed.
- User administration: admin lists users sorted by `fullName`, role filter + `email` sort, search.
- Departments: create; assign approver to department.
- Invitations: create → validate → accept (APPROVER, REQUESTER); **revoke invalidates token**.
- Workflows: create draft → validate (`valid:true`) → publish (`PUBLISHED`) → edit (new draft) → list versions; **instantiate from predefined template** (6 seeded templates).
- Requests/approvals: requester submits (auto `WAITING_FOR_APPROVAL`), approver approves → request **COMPLETED**; second request rejected → **REJECTED**; eligible approver **claims** task → status **IN_PROGRESS**; task history.
- Dashboards/observability: organization dashboard, workflow dashboard, analytics overview, requester request stats, SLA dashboard, escalations, audit logs, **audit chain integrity `valid:true`**, notifications + unread count.
- AI (mock): status, chat, admin workflow generation.
- No authentication, tenant-isolation, or CSP controls were weakened to make tests pass.

### 4.2 Browser E2E (33 checks, headless Chrome)
- Login page renders; invalid password shows inline error and stays on page; valid login redirects to dashboard; topbar shows signed-in user; session token stored; dashboard KPIs populated from the API.
- Authenticated visit to `login.html` redirects to dashboard; protected page after logout redirects to login.
- Pages load with live data: Departments (shows created department), Users (shows admin email), Invitations, Organization (shows org name), Workflows (shows created workflow), Templates, My Requests, Task Inbox, SLA, Analytics, Audit Logs, Notifications, Profile (email populated), AI Copilot.
- **UI logout** opens the profile menu, redirects to `login.html?loggedOut=1`, and clears the stored token.
- **Zero uncaught JavaScript errors** across visited pages.
- 18 screenshots captured for evidence.

> Note: one pre-existing email-delivery retry test is timing-sensitive and failed once in an isolated run; it passed on immediate re-run and in the final full suite. It is unrelated to the two fixes above.

---

## 5. Files Modified in F-11.5

| File | Change |
|---|---|
| `backend/src/main/java/com/flowforge/audit/service/AuditService.java` | Second-precision timestamp for audit hash + persistence |
| `backend/src/main/java/com/flowforge/audit/entity/AuditLog.java` | Second-precision `createdAt` in `@PrePersist` fallback |
| `backend/src/main/java/com/flowforge/user/UserRepository.java` | Replace role join + `DISTINCT` with `EXISTS` subquery in `findFilteredUserIds` |
| `backend/src/test/java/com/flowforge/notification/Phase10NotificationAndAuditIntegrationTest.java` | New regression test: audit `created_at` is second-precision and the chain verifies |

Pre-existing dirty files were **preserved unchanged** (not authored in this step): `FLOWFORGE_COMPLETE_AUDIT.md`, `backend/.settings/org.eclipse.jdt.core.prefs`, `InvitationService.java`, migrations `V5`–`V8`, `Phase4OrgDeptUserInvitationIntegrationTest.java`, `docker-compose.yml`, `frontend/nginx.conf`, and untracked `PRODUCTION_READINESS_AUDIT.md`.

---

## 6. Not Verified / Limitations

- **Docker Compose + Nginx reverse-proxy runtime (F-11.2):** not executed (Docker unavailable). F-11.3 remediations remain uncommitted and not runtime-verified.
- **TLS/HSTS end-to-end (F-11.4 P4):** not exercised; no HTTPS termination in this environment.
- **Browser coverage** is load + live-data + auth/nav; not every mutation form was driven through the UI (e.g., workflow-builder editing, delegation/send-back, SLA policy administration, mobile/responsive layouts). Key mutations were covered at the API level.
- **Email delivery:** invitations were validated/accepted via dev invitation tokens; real SMTP delivery was not exercised.
- **Pre-existing audit rows:** written with the old precision remain unverifiable; the fix covers records created after deployment.
- **Runtime artifacts** live only in the OS temp directory (screenshots + JSON result files); DB credentials were never printed or committed.

---

## 7. Git State

- Branch `main` @ `d547ab5` ("security: harden rate limiting and client IP handling").
- **Nothing staged; no commit; no push.**
- Working tree: 14 modified files + 1 untracked (`PRODUCTION_READINESS_AUDIT.md`). Changes from F-11.1 / F-11.3 / F-11.4 and this step are all preserved.

---

## 8. Document Control

- **This step:** Added this report and the four F-11.5 code/test changes; all other uncommitted work was preserved as-is.
- **Change tracking:** Nothing staged, committed, or pushed.
- **Next workstream:** F-11.6 intentionally not started; awaiting review.
