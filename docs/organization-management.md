# FlowForge Organization, Department, User & Invitation Management (Phase 4)

## 1. Organization Architecture

FlowForge is a **multi-tenant modular monolith** where `Organization` (`organizations`) is the tenant root entity. Every department, user, and invitation belongs to a single organization (`organization_id`), and all queries are strictly scoped to the authenticated caller's `CustomUserDetails.getOrganizationId()`.

### Organization Fields
| Field | Column | Notes |
|---|---|---|
| `id` | `id` (`CHAR(36)`) | UUID primary key |
| `name` | `name` | Display name (2–150 chars) |
| `slug` | `slug` (`UNIQUE`) | URL-safe lowercase slug (`^[a-z0-9]+(?:-[a-z0-9]+)*$`) |
| `description` | `description` | Optional summary (max 500 chars) |
| `contactEmail` | `contact_email` | Optional organization contact email |
| `contactPhone` | `contact_phone` | Optional phone / contact info (max 40 chars) |
| `industry` | `industry` | Optional industry or organization type |
| `status` | `status` | `ACTIVE` or `SUSPENDED` |
| `createdAt` / `updatedAt` | `created_at` / `updated_at` | Managed automatically via `BaseEntity` |

---

## 2. Department Structure

Each `Department` (`departments`) models an organizational unit inside an organization:
- `id`, `organization_id` (FK -> `organizations.id`), `name`, `code`, `description`, `manager_user_id` (nullable FK -> `users.id`), `status` (`ACTIVE` or `INACTIVE`), `created_at`, `updated_at`.
- **Uniqueness**: `(organization_id, name)` and `(organization_id, code)` are enforced both in MySQL/Flyway constraints and in `DepartmentService` (returning `409 Conflict` on duplicates within the same organization, while allowing identical names/codes across separate organizations).
- **Manager Assignment**: Optional `managerUserId` must belong to the same `organization_id` and be an active user.
- **Membership Counts**: Department listings and `/departments/{id}/stats` report real counts computed from `users`.

---

## 3. User Management

User accounts (`users`) are scoped to one organization and optionally assigned to one department (`department_id`).

- All responses use `UserResponse` or `UserProfileResponse` DTOs — `passwordHash`, JWT secrets, and internal security credentials are never serialized.
- **Search & Filters**: `GET /api/v1/users` supports search by full name or email, filters for `role`, `departmentId`, and `status`/`active`, plus bounded pagination (`page`, `size <= 100`) and allow-listed sorting.
- **Account Safeguards**:
  - Users cannot modify their own roles (`403 Forbidden`).
  - Users cannot deactivate their own account (`400 Bad Request`).
  - An organization must retain at least one active `ADMIN` user (`400 Bad Request` if attempting to deactivate or demote the last active `ADMIN`).
  - Users cannot be assigned to an `INACTIVE` or cross-tenant department.

---

## 4. Roles & Permissions

| Role | Capabilities | Restrictions |
|---|---|---|
| **ADMIN** | Create/update own organization settings, view admin dashboard, create/update/activate/deactivate departments, assign managers, list/edit/assign departments/roles/status for org users, create/list/revoke invitations | Scoped strictly to own `organization_id`; cannot change own roles or deactivate self; cannot invite `ADMIN` unless `flowforge.invitation.allow-admin-role=true` |
| **MANAGER** | View departments, view users within departments they manage or belong to, update info of departments they directly manage | No organization-wide admin dashboard, no role/status changes, no user invitations, cannot reassign department managers, `403` on other departments |
| **APPROVER** | View/edit own profile (`/users/me`), view own organization (`/organizations/me`) and departments | Cannot list org users, cannot modify org/departments, cannot manage invitations |
| **REQUESTER** | View/edit own profile (`/users/me`), view own organization (`/organizations/me`) and departments | Cannot list org users, cannot modify org/departments, cannot manage invitations |

---

## 5. Workspace Onboarding Paths

- **Create a new workspace:** public self-registration creates a new organization and assigns the creator as its initial `ADMIN`.
- **Join an existing workspace:** invitation acceptance creates the user in the invited organization with the invited role.
- **Controlled deployment bootstrap:** optional and disabled by default. It is only for explicitly controlled single-tenant deployments and requires a nonblank secret plus an explicit enable flag.

## 6. Invitation Flow

Email delivery via Spring Mail is scheduled for Phase 10. Until then, FlowForge generates secure invitations and exposes a **development-only preview link** (`deliveryMode: "DEV_PREVIEW"`) on creation without pretending an email was sent.

1. **Creation (`POST /api/v1/invitations`)**:
   - Generates a 32-byte `SecureRandom` URL-safe Base64 token.
   - Stores only the **SHA-256 hex digest** (`token_hash`, 64 chars) in `invitations`.
   - Sets expiry (`flowforge.invitation.expiration-hours`, default `72` hours).
   - Rejects duplicate emails already registered (`409`) or with an active `PENDING` invitation (`409`).
   - Rejects `ADMIN` invitations (`403`) unless `INVITATION_ALLOW_ADMIN_ROLE=true` is explicitly configured on the server.
2. **Validation (`GET /api/v1/invitations/validate?token=...`)**:
   - Public endpoint returning target organization, department, role, email, status, and validity. Automatically marks expired `PENDING` tokens as `EXPIRED`.
3. **Acceptance (`POST /api/v1/invitations/accept`)**:
   - Public endpoint accepting `{ token, fullName, password, confirmPassword }`.
   - Creates the `User` in the invitation's organization and department with the assigned role, marks the invitation `ACCEPTED`, and returns a signed JWT `AuthResponse`.
4. **Revocation (`DELETE /api/v1/invitations/{id}`)**:
   - `ADMIN` revokes a `PENDING` invitation within their organization (`REVOKED`).

---

## 6. API Endpoints

### Organizations (`/api/v1/organizations`)
- `POST /api/v1/organizations` *(ADMIN)* — Create organization
- `GET /api/v1/organizations/me` *(Authenticated)* — Get current user's organization
- `GET /api/v1/organizations/me/dashboard` *(ADMIN)* — Live user, department, and invitation summary
- `GET /api/v1/organizations/{id}` *(Authenticated, tenant-checked)* — Get organization by ID
- `PUT /api/v1/organizations/{id}` *(ADMIN, tenant-checked)* — Update organization settings & status

### Departments (`/api/v1/departments`)
- `POST /api/v1/departments` *(ADMIN)* — Create department
- `GET /api/v1/departments` *(Authenticated)* — Paginated list with `search`, `status`, `sortBy`, `sortDir`
- `GET /api/v1/departments/{id}` *(Authenticated, tenant-checked)* — Department details
- `PUT /api/v1/departments/{id}` *(ADMIN or assigned MANAGER)* — Update department
- `PATCH /api/v1/departments/{id}/status` *(ADMIN)* — Activate/deactivate department
- `GET /api/v1/departments/{id}/users` *(ADMIN or permitted MANAGER)* — List department members
- `GET /api/v1/departments/{id}/stats` *(Authenticated, tenant-checked)* — Department member stats

### Users (`/api/v1/users`)
- `GET /api/v1/users/me` *(Authenticated)* — Current user profile
- `PUT /api/v1/users/me` *(Authenticated)* — Update own `fullName`
- `GET /api/v1/users` *(ADMIN or scoped MANAGER)* — Search, filter (`role`, `departmentId`, `status`), paginate
- `GET /api/v1/users/{id}` *(ADMIN or scoped MANAGER)* — View user profile
- `PUT /api/v1/users/{id}` *(ADMIN)* — Update user profile details
- `PATCH /api/v1/users/{id}/status` *(ADMIN)* — Activate/deactivate account
- `PATCH /api/v1/users/{id}/department` *(ADMIN)* — Assign or clear department
- `PATCH /api/v1/users/{id}/roles` *(ADMIN)* — Assign roles (self-modification blocked)

### Invitations (`/api/v1/invitations`)
- `POST /api/v1/invitations` *(ADMIN)* — Create invitation + dev preview link
- `GET /api/v1/invitations` *(ADMIN)* — Paginated list with `search` & `status`
- `GET /api/v1/invitations/validate?token=...` *(Public)* — Validate token
- `POST /api/v1/invitations/accept` *(Public)* — Accept invitation and register
- `DELETE /api/v1/invitations/{id}` *(ADMIN)* — Revoke pending invitation

---

## 7. Multi-Tenant Isolation

- Every service derives the tenant from `CustomUserDetails.getOrganizationId()` extracted from the authenticated user loaded by `JwtAuthenticationFilter` — request bodies never override `organizationId`.
- Cross-tenant organization access/update (`GET/PUT /organizations/{otherId}`) returns `403 Forbidden`.
- Cross-tenant department, user, and invitation lookups use `AndOrganizationId(...)` repository methods and return `404 Not Found` (preventing cross-tenant IDOR and resource enumeration).

---

## 8. Database Schema (`V3__phase4_org_dept_invitations.sql`)

- **`organizations` additions**: `description`, `contact_email`, `contact_phone`, `industry`
- **`departments` additions**: `description`, `manager_user_id` (`fk_departments_manager` -> `users.id ON DELETE SET NULL`, `idx_departments_manager_id`)
- **`invitations` table**: `id`, `organization_id`, `department_id`, `role_id`, `invited_by_user_id`, `email`, `token_hash` (`UNIQUE`), `status`, `expires_at`, `accepted_at`, `created_at`, `updated_at`, with indexes `(organization_id, status)`, `(organization_id, email)`, and `(expires_at)`.

---

## 9. Local Setup & Verification

Configure optional Phase 4 environment variables in `.env` or your shell (defaults are already set in `application.properties`):
- `INVITATION_EXPIRATION_HOURS=72`
- INVITATION_ALLOW_ADMIN_ROLE=false
- `BOOTSTRAP_ENABLED=false` (controlled deployment bootstrap disabled by default)
- `BOOTSTRAP_SECRET` must be nonblank when bootstrap is explicitly enabled
- `FRONTEND_BASE_URL=http://127.0.0.1:5500`

Run the backend and serve `frontend/` via a static HTTP server (e.g., VS Code Live Server on port `5500` or `python -m http.server 5500 --directory frontend`), then open `/pages/dashboard.html`, `/pages/organization.html`, `/pages/departments.html`, `/pages/users.html`, `/pages/invitations.html`, and `/pages/profile.html`.
