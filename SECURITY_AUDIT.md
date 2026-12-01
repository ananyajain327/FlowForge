# FlowForge — Security & Quality Audit Report (Phase 13)

## 1. Scope & Methodology

- **Audit Scope**: Full-stack modular monolith (`backend/src/main/java/com/flowforge/**`, Flyway migrations `V1`–`V12`, Spring Security/JWT/CORS configuration, `pom.xml` dependencies, and `frontend/pages/*.html` + `frontend/assets/js/**/*.js`).
- **Methodology**:
  - Manual code review against **OWASP Top 10 (2021)** (Broken Access Control, Cryptographic Failures, Injection, Insecure Design, Security Misconfiguration, Vulnerable Components, Identification & Authentication Failures, Software & Data Integrity Failures, Security Logging & Monitoring Failures, SSRF).
  - Automated static pattern checks (`Select-String` across all controllers, repositories, native queries, and frontend `innerHTML` assignments; `node --check` on JS files).
  - Automated integration & security test verification via Spring Boot `MockMvc` + H2 (`mvn clean test`).
  - *Disclaimer*: This audit represents a thorough engineering code review and automated test verification—not an external third-party commercial penetration test.

---

## 2. Executive Summary of Findings

| ID | Severity | Finding | Affected Component | Status |
|---|---|---|---|---|
| **SEC-01** | **HIGH** | Missing brute-force / rate-limit protection on authentication & invitation acceptance endpoints | `AuthController`, `InvitationController`, `AuthRateLimiter` | **Fixed & Tested** |
| **SEC-02** | **MEDIUM** | Missing explicit HTTP security headers (`Referrer-Policy`, `Permissions-Policy`, `Content-Security-Policy`) and explicit `server.error` suppression | `SecurityConfig`, `application.properties` | **Fixed & Tested** |
| **SEC-03** | **MEDIUM** | Admin self-deactivation check in `PATCH /api/v1/users/{id}/status` | `UserManagementService` | **Verified Already Implemented & Tested** |
| **SEC-04** | **MEDIUM** | Email subject & recipient fields not explicitly stripped of CR/LF (`\r`, `\n`) before SMTP dispatch | `EmailDeliveryService` | **Fixed & Tested** |
| **SEC-05** | **MEDIUM** | Frontend notification `actionUrl` helper does not validate against `javascript:` / `data:` URI schemes | `notifications.js` | **Fixed** |
| **SEC-06** | **MEDIUM** | `ObjectOptimisticLockingFailureException` not explicitly mapped to HTTP `409 Conflict` in `GlobalExceptionHandler` | `GlobalExceptionHandler` | **Fixed** |
| **SEC-07** | **LOW** | JWT stored in Web Storage (`sessionStorage` / `localStorage`) for decoupled static frontend | `frontend/assets/js/auth.js` | **Accepted / Documented** (mitigated via `escapeHtml`, CSP, JTI revocation) |
| **SEC-08** | **LOW** | OpenAPI/Swagger UI enabled by default (`OPENAPI_ENABLED=true`) and MySQL `useSSL=false` in local default URL | `application.properties` | **Documented for Production Override** |

---

## 3. Detailed Findings

### SEC-01 — Missing Rate Limiting on Authentication Endpoints (HIGH)
- **Affected Component**: `POST /api/v1/auth/login`, `POST /api/v1/auth/register`, `POST /api/v1/invitations/accept`.
- **Risk**: Unlimited login/registration attempts enable credential stuffing, password brute-forcing, and automated workspace spam.
- **Reproduction Scenario**: Repeatedly `POST` invalid credentials to `/api/v1/auth/login`; all requests are processed without throttling.
- **Recommended Fix**: Introduce an in-memory sliding-window `AuthRateLimiter` keyed by client IP + normalized email (with configurable limit `flowforge.auth.rate-limit-per-minute`) returning HTTP `429 Too Many Requests` when exceeded.

### SEC-02 — Missing Hardened HTTP Security Headers & Error Suppression (MEDIUM)
- **Affected Component**: `SecurityConfig.java`, `application.properties`.
- **Risk**: Without `Referrer-Policy`, `Permissions-Policy`, and `Content-Security-Policy`, browsers have weaker defense-in-depth against XSS and referrer leakage. Without explicit `server.error.include-*` settings, default container error pages outside `@RestControllerAdvice` could leak details.
- **Recommended Fix**: Configure `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy`, and `Content-Security-Policy` in `SecurityConfig`, and set `server.error.include-stacktrace=never`, `server.error.include-message=never`, `server.error.include-exception=false`.

### SEC-03 — Admin Self-Deactivation Allowed (MEDIUM)
- **Affected Component**: `UserManagementService.updateUserStatus`.
- **Risk**: While `updateUserRoles` blocks self-role modification, an `ADMIN` can deactivate their own account, potentially locking out the organization's sole administrator.
- **Recommended Fix**: Reject self-deactivation (`targetUserId.equals(principal.getId()) && !nextActive`) with `BadRequestException` or `AccessDeniedException`.

### SEC-04 — Potential Email Header Injection (MEDIUM)
- **Affected Component**: `EmailDeliveryService.java`.
- **Risk**: If a subject or recipient string contains `\r` or `\n`, SMTP MIME headers could be manipulated.
- **Recommended Fix**: Strip `\r` and `\n` from email subjects and reject recipient addresses containing CR/LF characters.

### SEC-05 — Unvalidated `actionUrl` URI Scheme in Frontend Notifications (MEDIUM)
- **Affected Component**: `frontend/assets/js/pages/notifications.js`.
- **Risk**: Rendering a notification `actionUrl` directly in `href="..."` without scheme validation could allow `javascript:` links if untrusted data ever entered the column.
- **Recommended Fix**: Restrict `resolveHref(actionUrl)` to relative paths (rejecting `javascript:`, `data:`, `vbscript:`, or protocol-relative `//` URLs).

### SEC-06 — Optimistic Lock Exception Mapping (MEDIUM)
- **Affected Component**: `GlobalExceptionHandler.java`.
- **Risk**: Concurrent updates throwing `ObjectOptimisticLockingFailureException` would fall through to the generic `500 Internal Server Error` handler instead of returning `409 Conflict`.
- **Recommended Fix**: Add an `@ExceptionHandler(ObjectOptimisticLockingFailureException.class)` returning `409 Conflict`.

### SEC-07 — Frontend JWT Storage in Web Storage (LOW — Accepted)
- **Affected Component**: `frontend/assets/js/auth.js`.
- **Risk**: Storing JWTs in `sessionStorage`/`localStorage` is readable by any JS running in the origin if XSS were introduced. Migrating to `HttpOnly` cookies would require rewriting the decoupled static-frontend Bearer auth architecture.
- **Mitigations**: Strict `FlowUI.escapeHtml` encoding across 330+ DOM insertion points, CSP headers, server-side JTI revocation on `/auth/logout`, and automatic expiry checks.

### SEC-08 — Development Defaults in `application.properties` (LOW — Production Config)
- **Affected Component**: `backend/src/main/resources/application.properties`.
- **Risk**: `OPENAPI_ENABLED=true`, `AI_MOCK_ENABLED=true`, and `useSSL=false` are convenient for local development but must be overridden in production (`OPENAPI_ENABLED=false`, `AI_MOCK_ENABLED=false`, TLS-enabled MySQL, explicit `CORS_ALLOWED_ORIGINS`, strong `JWT_SECRET`).

---

## 4. Controls Verified as Strong

- **Password Hashing**: `BCryptPasswordEncoder` (`PasswordEncoder`), password hashes never serialized in DTOs.
- **JWT Security**: HMAC-SHA256 (`jjwt 0.12.6`) with enforced minimum 32-byte `JWT_SECRET`, `exp` validation, server-side JTI revocation (`revoked_tokens`), and `userDetails.isEnabled() && userDetails.isAccountNonLocked()` (checks both user active flag and organization `ACTIVE` status).
- **RBAC & Tenant Isolation**: `@EnableMethodSecurity` with `@PreAuthorize` across all admin/manager/approver endpoints and `organization_id` scoping on repository/service queries.
- **SQL Injection**: Zero `nativeQuery = true` or `createNativeQuery` usages; all JPA/JPQL/Specification queries are parameterized; `PaginationUtils` enforces `MAX_PAGE_SIZE = 100` and allow-listed sort fields.
- **CSV Formula Injection**: Neutralized in both `AnalyticsService` and `AuditService` (`csvCell`).
- **AI Guardrails**: `AiSecurityGuard` blocks prompt injection and redacts secrets; `AiWorkflowValidationService` validates JSON schemas and rejects `<script>` / SQL-like payloads; AI never auto-publishes workflows or approves tasks.
- **Audit Logs**: Append-only persistence with per-organization SHA-256 hash chaining (`previous_hash`, `entry_hash`) and integrity verification endpoint (`/api/v1/audit-logs/verify-integrity`). *(Note: As with any relational DB table, a privileged DBA with direct SQL access could alter rows, which `/verify-integrity` is designed to detect.)*
- **File Uploads**: No server-side `MultipartFile` upload endpoints exist in the current codebase.
