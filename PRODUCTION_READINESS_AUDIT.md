# FlowForge — Production Readiness Audit (F-11)

> **Document type:** Production readiness audit findings, evidence, and deployment prerequisites
> **Date:** 2026-12-05
> **Scope:** F-11.1 → F-11.4 (MySQL 8.4 migration, Docker/Compose runtime, Nginx edge, security configuration)
> **Method:** Read-only code/config inspection; Flyway + backend test execution; isolated MySQL 8.4.9 validation; static reverse-proxy review. No application code or configuration was changed to produce this document.
> **Working tree:** Contains pre-existing uncommitted modifications (F-11.1 migration edits, F-11.3 Nginx/Compose edits, and earlier protected files). Nothing was staged, committed, or pushed.

## Legend (status vocabulary)

| Marker | Meaning |
|---|---|
| **VERIFIED (code)** | Control confirmed by reading source; behavior is implemented as described. |
| **VERIFIED (test/runtime)** | Confirmed by executing tests or against a running instance. |
| **REMEDIATED (working tree, uncommitted)** | Fix present in the working tree but not committed/merged and not runtime-verified. |
| **NOT VERIFIED / BLOCKED** | Could not be confirmed in this environment. |
| **DEPLOYMENT PREREQUISITE (NOT COMPLETED)** | Operator/deployment action required before public exposure. **Not done by this audit.** |

---

## 1. F-11 Workstream Status

| Item | Area | Verdict | Notes |
|---|---|---|---|
| F-11.1 | MySQL 8.4 migration compatibility | **VERIFIED (test/runtime)** | Flyway `V1`–`V14` applied cleanly on MySQL 8.4.9; H2 suite 103/103 pass; prod profile `/api/v1/health` returned 200 with `databaseProduct:MySQL`; constraint checks passed. Migration edits (`V5`–`V8`) are **uncommitted**. |
| F-11.2 | Docker / Compose runtime verification | **NOT VERIFIED / BLOCKED** | Docker and Docker Compose are not installed in this environment. No images built, no containers run, no runtime assertions made. **Do not treat as complete.** |
| F-11.3 | Nginx / reverse-proxy static audit | **PASSED WITH ISSUES (static only)** | Two issues remediated in the working tree (XFF spoofing, backend port binding). TLS/HSTS and error-page headers remain open. Runtime verification remains **BLOCKED** (no Docker). |
| F-11.4 | Production security configuration audit | **PASS (no High/Critical code defects)** | 11 focus areas reviewed. Remaining items are deployment prerequisites and deferred engineering improvements. Documentation only; no code changed. |

---

## 2. Findings and Severity

Severity reflects deployment impact when exposed to the public internet. All findings are Low–Medium; **no High/Critical code defects were found in F-11.4**.

### 2.1 F-11.4 — Security configuration

| ID | Severity | Finding | Evidence (file:line) |
|---|---|---|---|
| F-11.4-01 | **MEDIUM** | First-admin bootstrap endpoint is publicly reachable and, when `BOOTSTRAP_SECRET` is unset, accepts the first caller that wins the "zero ADMIN exists" race on a fresh database. | `AuthenticationService.java:68-77` (secret enforced **only if configured**); `application.properties:89` (`BOOTSTRAP_SECRET` default empty); `.env.example:27` (`BOOTSTRAP_SECRET=` empty); public matcher `SecurityConfig.java:78-83` |
| F-11.4-02 | **MEDIUM** | No account lockout after repeated failed logins; only per-IP+email rate limiting is applied. | `AuthController.java:69-70`; rate limiter only (`flowforge.auth.rate-limit-per-minute`, `application.properties:88`) |
| F-11.4-03 | **LOW/MEDIUM** | Password maximum is 100 chars, exceeding BCrypt's 72-byte input limit; long passwords are silently truncated, so two passwords differing only after byte 72 authenticate equivalently. | `RegisterRequest.java:21`; `AcceptInvitationRequest.java:16`; encoder `SecurityConfig.java:137-138` |
| F-11.4-04 | **LOW** | Invitation token is accepted as a query parameter on a public GET endpoint, so it can leak into access/proxy logs, browser history, and `Referer`. | `InvitationController.java:78-88` (`GET /invitations/validate?token=`) |
| F-11.4-05 | **LOW** | Revoked-token records are never purged; the repository exposes a delete method that is not scheduled. | `RevokedTokenRepository.java:12` (`deleteByExpiresAtBefore` unused); no purge scheduler |
| F-11.4-06 | **LOW** | Public health endpoint discloses the database product name. | `HealthController.java:39,50` |
| F-11.4-07 | **LOW** | Default trusted-proxy set includes all RFC1918 ranges and is not overridden in the prod profile; broader than necessary for most deployments. | `ClientIpResolver.java:26`; not overridden in `application-prod.properties` |
| F-11.4-08 | **LOW/MEDIUM (deploy)** | HSTS is disabled by default and is not configured in the prod profile or `.env.example`; enabling it without correct HTTPS termination would break clients. | `SecurityConfig.java:55-62`; `:105-111` |
| F-11.4-09 | **LOW** | Auth/AI rate limiters are per-JVM, in-memory windows (not shared across replicas; reset on restart). | `AuthRateLimiter.java`; `AiRateLimiter.java:14-22` (carry-forward F-10) |

### 2.2 F-11.3 — Nginx / edge (static review)

| ID | Severity | Finding | Evidence / status |
|---|---|---|---|
| F-11.3-01 | **HIGH** | Spoofable `X-Forwarded-For`: Nginx forwarded `$proxy_add_x_forwarded_for`, letting a client prepend an arbitrary IP that the backend (left-most trust) would use for rate limiting/audit. | **REMEDIATED (working tree, uncommitted):** `frontend/nginx.conf:20` now `proxy_set_header X-Forwarded-For $remote_addr;` |
| F-11.3-02 | **MEDIUM** | Backend port `${SERVER_PORT}` was published on all host interfaces, bypassing the reverse proxy. | **REMEDIATED (working tree, uncommitted):** `docker-compose.yml:60` now binds `127.0.0.1:${SERVER_PORT:-8080}:8080` |
| F-11.3-03 | **MEDIUM** | No TLS/HSTS at the edge; Nginx listens on `80` only. | **OPEN** — must terminate TLS (Caddy/Nginx + Let's Encrypt) and enable HSTS behind it. |
| F-11.3-04 | **LOW** | Nginx-generated error pages lack the app security headers. | **OPEN** — emitted only by Nginx, not the Spring filter chain. |

---

## 3. Evidence — Verified Controls (code)

These are implemented correctly and confirmed by reading source; they are **not** deployment actions.

| Area | Verified control | Evidence (file:line) |
|---|---|---|
| JWT signing | HS256 pinned on sign **and** verify (prevents `alg=none`/algorithm confusion) | `JwtService.java:56,62` |
| JWT secret | Startup fail-fast if secret blank or < 32 bytes | `JwtService.java:21,29-39` |
| JWT claims/lifetime | `jti` per token, `sub`, `uid`, `orgId`, `roles`, expiry enforced by JJWT | `JwtService.java:43-65` |
| Token revocation | Logout persists `jti`; filter rejects revoked tokens | `AuthenticationService.java:220-245`; `JwtAuthenticationFilter.java:58-63` |
| Live authz state | User reloaded from DB per request (immediate deactivation/role changes) | `JwtAuthenticationFilter.java:65-76` |
| Password hashing | BCrypt | `SecurityConfig.java:137-138` |
| Login error handling | Generic `Invalid email or password` (no user enumeration); failure audited only for existing users | `AuthenticationService.java:160-209`; `:186` |
| Self-registration role | Server forces `REQUESTER`; no self-assigned `ADMIN` | `AuthenticationService.java:140-150` |
| RBAC | Method-level `@PreAuthorize` on privileged routes; roles from DB | `InvitationController.java:45,57,105`; `AiCopilotController.java:62,74,132,206,222`; `UserManagementController.java` |
| Privilege escalation | Admin cannot change own roles | `UserManagementService.java` (`updateUserRoles`) |
| Tenant isolation | Org-scoped lookups (`findByIdAndOrganizationId`, principal org) across auth/user/invitation/AI | `AiChatService.java:54-56,135-137,143-147,157-161`; `UserManagementService.java`; `InvitationService.java` |
| Bootstrap secret comparison | Constant-time `MessageDigest.isEqual` **when secret is set** | `AuthenticationService.java:71-77` |
| Invitation tokens | Random token; SHA-256 hash stored; constant-time hash compare; expiry/state checks; admin-role gate; IP-only throttle; token never used as rate-limit key | `InvitationService.java`; `InvitationController.java:84-98` |
| Session model | Stateless; CSRF disabled (header-token, no cookies) | `SecurityConfig.java:68-71` |
| CORS | Explicit origin allowlist, bounded methods/headers, `allowCredentials(false)` | `CorsConfig.java:28-33` |
| Security headers | nosniff, `X-Frame-Options:DENY`, referrer policy, permissions policy, strict API CSP (docs-scoped relaxation) | `SecurityConfig.java:98-133` |
| Error leakage | Stacktrace/message/exception suppressed | `application.properties:94-96`; `application-prod.properties:32-35` |
| Prod DB safety | `ddl-auto=validate`, `flyway.clean-disabled=true` | `application-prod.properties:14-18` |
| Prod API surface | OpenAPI/Swagger disabled in prod (and gated in security) | `application-prod.properties:20-23`; `SecurityConfig.java:52-53,88-90,113-133` |
| AI credential handling | API key server-side only (request header); status exposes boolean only; no key ever serialized to clients | `GeminiAiProviderClient.java:73`; `AiUsageService.java:26-37`; `AiStatusResponse.java` |
| AI prompt/sensitive-data safety | Prompt-injection guard, secret redaction, untrusted-data wrapping | `AiSecurityGuard.java`; `AiChatService.java:48,64,79,84,90` |
| Audit sensitive data | Regex redaction of password/token/secret/apiKey; CSV formula-injection neutralization | `AuditService.java:49-51,103-105,286-291` |
| Logging hygiene | No `System.out`/`stderr`; no secret values in log statements | repo scan |

---

## 4. Verified Controls vs. Deployment Prerequisites (explicit distinction)

> **Verified control** = the code already does the right thing. **Deployment prerequisite** = the operator must still supply/configure something before public exposure. Prerequisites below are **NOT COMPLETED** by this audit.

### 4.1 Verified controls (code enforces behavior)

- JWT secret **minimum length is enforced** (`JwtService.java:29-39`) — the *check* exists and is verified.
- Revocation, stateless sessions, CSP/header hardening, CORS allowlist mechanics, tenant scoping, constant-time bootstrap-secret compare (when set), invitation hashing, and AI key non-exposure are implemented and verified.

### 4.2 Deployment prerequisites (**NOT COMPLETED**)

| # | Prerequisite | Why (linked finding) | Evidence of current gap |
|---|---|---|---|
| P1 | **`BOOTSTRAP_SECRET` must be mandatory and non-empty in every non-local production deployment.** | Public bootstrap is otherwise open until the first admin exists (F-11.4-01). | `application.properties:89` default empty; `.env.example:27` empty; enforcement is conditional (`AuthenticationService.java:71-77`). |
| P2 | **Supply `JWT_SECRET` meeting the existing minimum length (≥ 32 bytes).** The app will fail fast if absent/short. | Signing required; fail-fast is verified, but the secret itself must be provisioned (F-11.4 — config). | `JwtService.java:29-39`; `.env.example:22` placeholder. |
| P3 | **Configure trusted proxies narrowly** (only the actual edge/proxy addresses/CIDRs). | Broad RFC1918 trust widens IP-spoofing surface for rate limiting/audit (F-11.4-07). | `ClientIpResolver.java:26` default `127.0.0.1,::1,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`; no override in `application-prod.properties`. |
| P4 | **Enable HSTS only behind correctly configured HTTPS termination.** | HSTS on plain HTTP/misconfigured TLS breaks clients (F-11.4-08, F-11.3-03). | `SecurityConfig.java:55-62` default `false`; not set in prod profile or `.env.example`. |
| P5 | **Restrict CORS to actual deployment origins.** | Over-broad origins widen cross-origin reach (F-11.4). | `application-prod.properties:29` default `http://localhost,http://127.0.0.1`; `.env.example:33` lists dev origins. |
| P6 | **Redact invitation tokens from access/proxy logs.** | Token-in-query can persist in logs/Referer (F-11.4-04). | `InvitationController.java:81`; default proxy access logs record `$request_uri`. |
| P7 | Run an **isolated MySQL 8.4** and set `SPRING_PROFILES_ACTIVE=prod` with `DB_*` credentials. | Migration parity verified only against isolated MySQL 8.4.9 (F-11.1). | `application-prod.properties:7-12`. |
| P8 | Keep `OPENAPI_ENABLED=false` and `AI_MOCK_ENABLED=false` in production. | Avoid docs exposure and non-real AI behavior. | `application-prod.properties:20-26`. |
| P9 | Do **not** publish MySQL `3306` or the backend port publicly; bind backend to loopback behind the proxy. | Direct backend/db access bypasses the edge. | `docker-compose.yml:60` (backend loopback — **uncommitted fix**); DB port not published. |
| P10 | Complete bootstrap **once**, then confirm an `ADMIN` exists and the endpoint is effectively closed. | Closes the bootstrap race window after provisioning. | `AuthenticationService.java:68-70`. |

---

## 5. Required Deployment Actions (operator checklist — NOT executed here)

1. Set `SPRING_PROFILES_ACTIVE=prod`.
2. Provision `JWT_SECRET` ≥ 32 bytes (e.g., `openssl rand -base64 48`). **(P2)**
3. Provision strong `DB_PASSWORD` / `DB_ROOT_PASSWORD`; keep `3306` firewalled. **(P7, P9)**
4. Set a non-empty `BOOTSTRAP_SECRET` and use it for the one-time admin bootstrap; then verify an `ADMIN` exists. **(P1, P10)**
5. Set `CORS_ALLOWED_ORIGINS` and `FRONTEND_BASE_URL` to the real HTTPS origin(s). **(P5)**
6. Terminate TLS at the proxy and only then set `flowforge.security.hsts.enabled=true` (with `max-age`/`include-subdomains` as appropriate). **(P4)**
7. Override `flowforge.security.trusted-proxies` to the exact edge/proxy addresses. **(P3)**
8. Redact `token` query parameters in access/proxy logging (or move validation to a POST body — see deferred). **(P6)**
9. Keep `OPENAPI_ENABLED=false`, `AI_MOCK_ENABLED=false`. **(P8)**
10. Keep the backend bound to loopback behind the proxy (apply/commit the F-11.3 compose fix) and preserve the Nginx `X-Forwarded-For $remote_addr` fix. **(F-11.3-01/02)**
11. Runtime-verify the Docker/Compose stack in an environment where Docker is available (F-11.2 remains **BLOCKED**).

---

## 6. Deferred Engineering Improvements (code changes intentionally not made in this documentation-only step)

| # | Improvement | Related finding |
|---|---|---|
| D1 | Make bootstrap effectively fail-closed in production (e.g., require a non-empty `BOOTSTRAP_SECRET` under `prod`), rather than relying on operator discipline. | F-11.4-01 / P1 |
| D2 | Add account lockout / progressive backoff after N failed logins in addition to IP+email rate limiting. | F-11.4-02 |
| D3 | Enforce password maximum at BCrypt's 72-byte limit (or byte-length validation) to eliminate silent truncation. | F-11.4-03 |
| D4 | Move `POST /invitations/validate` (or accept the token via header) and stop accepting it in the URL; update the frontend client accordingly. | F-11.4-04 / P6 |
| D5 | Schedule periodic purge of `revoked_tokens` via `deleteByExpiresAtBefore`. | F-11.4-05 |
| D6 | Minimize public health payload (drop DB product name) or restrict the detailed probe to internal networks. | F-11.4-06 |
| D7 | Replace `InetAddress.getByName` in `ClientIpResolver` with literal-only IP parsing (avoid DNS lookups). | F-11.4-07 (F-10) |
| D8 | Move auth/AI rate limiting and usage counters to a shared store (e.g., Redis) or formally document the single-instance constraint. | F-11.4-09 (F-10) |
| D9 | Add TLS/HSTS and security headers on Nginx-generated error pages. | F-11.3-03/04 |
| D10 | Complete Docker/Compose runtime verification. | F-11.2 (BLOCKED) |

---

## 7. Scope Limitations / Not Verified

- **F-11.2 (Docker/Compose runtime):** Not performed — Docker/Compose unavailable. Do not represent as verified.
- **F-11.3 runtime behavior:** Static review only. The two remediations are present in the working tree but **uncommitted** and **not runtime-verified**.
- **F-11.1:** Verified against an isolated, disposable MySQL 8.4.9 instance and the H2 test suite; the Windows MySQL service on `3306` was not touched.
- All findings are based on source inspection; no live penetration testing of a production deployment was performed.

---

## 8. Document Control

- **This step:** Documentation only. No application code or configuration modified. The two working-tree remediations referenced (F-11.3-01/02) and the F-11.1 migration edits pre-date this document and are preserved unchanged.
- **Change tracking:** Nothing staged, committed, or pushed. Existing dirty files and uncommitted changes were preserved.
