# Phase 2 Verification (Isolated)

Date: 2026-12-08  
Scope: Phase 2 secure functionality/integration hardening fixes only (no unrelated audit/notification/SLA/workflow refactors, no staging/commit/push).

## Safety / Preconditions

- No commit/staging/push performed.
- Local H2 DB not modified or used for Maven tests: `C:\Users\anany\AppData\Local\FlowForge\data\flowforge_local.mv.db` (Length `495616`, LastWriteTime `07-12-2026 23:58:26`).
- Local secrets path not touched: `%LOCALAPPDATA%\FlowForge\secrets`.
- No destructive git commands used (`reset/checkout/restore/stash/clean/add .` not used).
- MySQL service/port `3306` not touched. No Docker runtime started for verification.

## Changes Verified (Phase 2 scope)

- Task-scoped delegation candidates endpoint added: `GET /api/v1/tasks/{id}/delegation-candidates` (controller service-authorized; no `/users` broad list required by task-detail UI).
- Delegation candidate scope hardened in service/repository:
  - active users only, same org only
  - excludes current actor
  - task authorization/actionability checks enforced (approval task, open status, step allows reassignment, actor is assignee/admin/manager/eligible)
  - required role resolved conservatively: task assigned role -> workflow step assignee role -> `ADMIN` fallback when role is null (prevents broad user set)
  - department-constrained when task department is present
- Frontend task detail uses task-scoped endpoint and handles empty eligible list.
- SLA page/nav restricted to ADMIN/MANAGER (UI guard; backend already role-restricted).
- Accidental frontend regressions corrected:
  - `frontend/assets/js/pages/auth.js`: removed BOM, restored original password-strength labels, restored original `showInlineAlert(elementId, message)` behavior/signature; kept forgot-password reset flow removed.
  - `frontend/pages/login.html`: removed BOM, fixed title to valid UTF-8 `Sign In — FlowForge`, kept "Forgot password? Contact admin" text (no reset flow).
- FILE upload handling made honest (metadata-only limitation): file inputs disabled with warning; workflow test-submit does not capture/submit filename.
- Global search toast clarified as page-local (no fake global search claim).

## Commands Run / Evidence

### UTF-8 / BOM verification (passed)
- Python byte check: `bom=False utf8=True` for
  - `frontend/assets/js/pages/auth.js`
  - `frontend/pages/login.html`
  - `frontend/assets/js/api.js`
  - `frontend/assets/js/form-renderer.js`
  - `frontend/assets/js/pages/sla.js`
  - `frontend/assets/js/pages/task-detail.js`
  - `frontend/assets/js/pages/workflows.js`
  - `frontend/assets/js/shell.js`

### Node syntax checks (passed)
- `node --check frontend/assets/js/api.js frontend/assets/js/form-renderer.js frontend/assets/js/pages/auth.js frontend/assets/js/pages/sla.js frontend/assets/js/pages/task-detail.js frontend/assets/js/pages/workflows.js frontend/assets/js/shell.js`
- Result: `JS_OK`

### Backend tests (passed)
- `cd backend; .\mvnw.cmd -Dtest=TaskDelegationCandidateIntegrationTest test`
  - Result: `Tests run: 5, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`
- `cd backend; .\mvnw.cmd "-Dtest=NotificationOutboxRetryPolicyTest,NotificationOutboxStoreIntegrationTest,NotificationOutboxWorkerIntegrationTest,NotificationOutboxWorkerAtomicityIntegrationTest,NotificationOutboxWorkerRollbackIntegrationTest,EmailOutboxConcurrencyIntegrationTest,SlaAndEscalationIntegrationTest" test`
  - Result: `Tests run: 37, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS` (executed before final null-role test expansion; delegation/full suite rerun after latest edit)
- `cd backend; .\mvnw.cmd test`
  - Result: `Tests run: 156, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`

## Regression Coverage Added

`TaskDelegationCandidateIntegrationTest` covers:
- task-scoped candidate list excludes current actor, inactive user, other-org user, and non-eligible requester
- requester cannot list candidates for unrelated task (`403`)
- cross-tenant admin cannot list candidates for another org task (`404`)
- null required role (USER-assigned task) uses conservative fallback (no broad candidate set; excludes self/inactive/cross-tenant/requester/other approvers)
- department-scoped `DEPARTMENT_MANAGER` task returns only same-department manager candidates (excludes admin/other-dept manager/inactive/cross-tenant/requester)

## Not Verified / Limitations (explicit)

- No browser/Selenium/E2E role-journey execution (no frontend E2E harness in repo).
- No Docker Compose / Nginx runtime verification.
- No real MySQL/Flyway runtime migration verification against a running MySQL instance (`3306` local service is off-limits).
- File upload remains metadata/UI-limited: backend has no multipart upload/storage endpoint; FILE request inputs are disabled and not submitted.
- Password reset remains unsupported (contact-admin only).
- Global search remains page-local only.

## Residual Risk Notes

- Worktree contains many unrelated pre-existing dirty/untracked files from earlier workstreams; Phase 2 staging must be hunk/file selective.
- `TaskService.java` and `UserRepository.java` are mixed files (Phase 2 changes plus pre-existing unrelated changes); do not stage whole files.
