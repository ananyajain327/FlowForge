# FlowForge Authentication & RBAC Guide (Phase 3)

## 1. Authentication Architecture

FlowForge uses **stateless JWT (JSON Web Token) authentication** backed by **Spring Security**, **BCrypt password hashing**, and **MySQL-backed token revocation** (`revoked_tokens`) for immediate server-side logout.

```text
Client (HTML/JS)
   │  POST /api/v1/auth/login (email + password)
   ▼
AuthenticationManager ──► CustomUserDetailsService ──► MySQL (users + roles + orgs)
   │  BCrypt verifies password_hash
   ▼
JwtService ──► Signs HS256 JWT with jti, sub (email), uid, orgId, roles, exp
   │
   ▼
Subsequent Requests: Authorization: Bearer <jwt>
   │
   ▼
JwtAuthenticationFilter
   1. Verifies signature & expiration
   2. Checks jti is NOT in revoked_tokens
   3. Loads active UserDetails & sets SecurityContextHolder
   4. Enforces @PreAuthorize role rules
```

---

## 2. Workspace Registration Flow (POST /api/v1/auth/register)

- Accepts `fullName`, `email`, `password`, `confirmPassword`, and `organizationName`.
- Normalizes email (`trim().toLowerCase()`).
- Rejects duplicate emails (`409 Conflict`).
- Enforces password match and password strength (`8–100` chars, at least one uppercase letter, one lowercase letter, and one digit).
- Hashes passwords with **BCrypt** (`BCryptPasswordEncoder`). Plain-text passwords are never stored or logged, and `passwordHash` is never returned.
- Creates a new isolated `Organization` with a unique URL-safe `slug`.
- **Initial Workspace Admin**: Self-registration creates a new organization workspace and assigns the creator **ADMIN** on the server for that new workspace only. Users cannot supply roles, organization IDs, or admin flags in the request DTO.
- **Existing Workspaces**: Joining an existing organization is invitation-only and preserves the invited role.

### Example Request & Response
```json
POST /api/v1/auth/register
{
  "fullName": "Ananya Jain",
  "email": "ananya@example.edu",
  "password": "ExamplePass123",
  "confirmPassword": "ExamplePass123",
  "organizationName": "Apex Institute"
}
```
```json
201 Created
{
  "success": true,
  "message": "Workspace created successfully",
  "data": {
    "accessToken": "<jwt-access-token>",
    "tokenType": "Bearer",
    "expiresInMs": 86400000,
    "expiresAt": "2026-12-01T13:15:00Z",
    "user": {
      "id": "550e8400-e29b-41d4-a716-446655440000",
      "fullName": "Ananya Jain",
      "email": "ananya@example.edu",
      "organizationId": "660e8400-e29b-41d4-a716-446655440001",
      "organizationName": "Apex Institute",
      "roles": ["ADMIN"],
      "active": true
    }
  }
}
```

---

## 3. Login Flow (`POST /api/v1/auth/login`)

- Normalizes email and delegates credential verification to Spring Security's `AuthenticationManager`.
- Rejects disabled users or suspended organizations.
- Returns **`401 Unauthorized`** with `"Invalid email or password"` regardless of whether the email exists or the password was wrong (preventing account enumeration).

---

## 4. JWT Lifecycle & Logout Design

### Claims Included
- `jti` (UUID): Unique token identifier used for server-side revocation
- `sub`: Normalized user email
- `uid`: User UUID
- `orgId`: Organization UUID
- `roles`: User's assigned role names
- `iat` / `exp`: Issued-at and expiration timestamps

Sensitive fields (passwords, password hashes, secrets) are never placed inside the JWT.

### Client-Side Logout vs. Expiration vs. Server-Side Revocation
- **Client-side logout alone** (deleting the token from browser storage) does **not** invalidate a JWT—anyone holding a copy of the token could still replay it until `exp` passes.
- **Token expiration (`exp`)** limits exposure window (`JWT_EXPIRATION_MS`, default 24 hours).
- **Server-side token revocation (`POST /api/v1/auth/logout` + `revoked_tokens` table via `V2__add_revoked_tokens.sql`)**: When a user logs out, FlowForge extracts the JWT's `jti` and stores `(jti, user_id, expires_at)` in `revoked_tokens`. `JwtAuthenticationFilter` rejects any token whose `jti` exists in `revoked_tokens`, immediately invalidating the token on the server without needing Redis.

---

## 5. Roles & Permissions (RBAC)

| Role | Spring Authority | Intended Scope |
|---|---|---|
| `ADMIN` | `ROLE_ADMIN` | Organization-wide configuration, workflows, user/department management |
| `MANAGER` | `ROLE_MANAGER` | Team oversight, overdue task monitoring, SLA escalations, task reassignment |
| `APPROVER` | `ROLE_APPROVER` | Review and decide assigned approval tasks |
| `REQUESTER` | `ROLE_REQUESTER` | Submit requests, track progress, respond to change requests |

### Endpoints Implemented in Phase 3
- POST /api/v1/auth/register *(Public, creates a new workspace + initial ADMIN)*
- POST /api/v1/auth/bootstrap-admin *(Disabled by default; controlled deployment bootstrap only when explicitly enabled with a nonblank secret)*
- `POST /api/v1/auth/login` *(Public)*
- `POST /api/v1/auth/logout` *(Authenticated)*
- `GET /api/v1/users/me` *(Authenticated)*
- `PUT /api/v1/users/me` *(Authenticated — updates `fullName` only; ignores/prevents role or status changes)*
- Temporary RBAC verification endpoints (`@PreAuthorize`):
  - `GET /api/v1/admin/test` (`ADMIN`)
  - `GET /api/v1/manager/test` (`MANAGER`)
  - `GET /api/v1/approver/test` (`APPROVER`)
  - `GET /api/v1/requester/test` (`REQUESTER`)

---

## 6. Environment Variables

| Variable | Description |
|---|---|
| `JWT_SECRET` | **Required.** Random signing secret, minimum 32 bytes (256 bits). Never commit real values. |
| `JWT_EXPIRATION_MS` | Access token lifetime in milliseconds (default `86400000` = 24h) |
| `OPENAPI_ENABLED` | Set `true` in local development, `false` in production |

---

## 7. Frontend Integration & Token Storage Tradeoffs

- `frontend/assets/js/config.js` centralizes `apiBaseUrl` (`http://localhost:8080/api/v1` by default).
- `frontend/assets/js/api.js` attaches `Authorization: Bearer <token>` and handles `401` redirects cleanly.
- `frontend/assets/js/auth.js` stores the JWT in `sessionStorage` by default (or `localStorage` if "Keep session active" is checked) and clears both on sign-out.
- **Tradeoff (`localStorage`/`sessionStorage` vs. `HttpOnly` Cookies)**:
  - *Web Storage* works seamlessly across separate static frontend (`:5500`) and Spring Boot (`:8080`) origins without complex `SameSite=None; Secure` HTTPS cookie setup in local dev, and is immune to CSRF because Bearer headers are not sent automatically by browsers. However, Web Storage **is accessible to JavaScript**, making strict XSS prevention mandatory (`FlowUI.escapeHtml`, `textContent`, never logging tokens).
  - *HttpOnly Cookies* protect tokens from JS XSS reads, and can be adopted in a future production hardening phase when serving frontend and backend under HTTPS on the same site.

---

## 8. Running Security Tests

```powershell
cd backend
.\mvnw.cmd test
```
Tests run against H2 in MySQL compatibility mode (`application-test.properties`) and verify registration, BCrypt hashing, duplicate email/weak password rejection, login, JWT signature/expiry validation, server-side logout revocation, RBAC `200`/`403` enforcement, and profile update restrictions.
