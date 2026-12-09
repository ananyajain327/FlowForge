# FlowForge

**Configurable Workflow Automation & SLA Management Platform**

> **Live Demo:** https://flowforge-wlpi.onrender.com/

FlowForge enables colleges, offices, small businesses, and organizations to automate repetitive approval and task-management workflows without writing code. Administrators design reusable workflows and SLA rules, requesters submit structured requests, approvers act from a prioritized inbox, overdue tasks trigger automated reminders and escalations, and every event is recorded for analytics and auditing.

---

## Project Vision & Use Cases

Organizations often manage approvals over scattered emails, spreadsheets, and chat messages—leading to missed deadlines and zero visibility. FlowForge centralizes:

- College leave & event permission requests
- Purchase & expense reimbursement approvals
- IT support tickets & equipment requests
- Employee onboarding & document sign-offs

---

## User Roles

| Role | Core Capabilities |
|---|---|
| **ADMIN** | Manage organization, departments, users, roles; design/publish workflow versions; configure SLAs; view analytics & audit logs |
| **REQUESTER** | Submit requests via dynamic forms, track real-time progress, provide requested changes, cancel eligible requests |
| **APPROVER** | View assigned task inbox, approve, reject, or request changes with comments |
| **MANAGER** | Monitor team tasks, track overdue items, reassign tasks, handle SLA escalations |

---

## Architecture Overview

FlowForge is built as a **Modular Monolith** using a clean layered backend:

```mermaid
flowchart LR
  User["Browser (HTML5 + Bootstrap 5 + Vanilla JS)"] --> Nginx["Nginx Frontend Container (:80)"]
  Nginx -->|"/api/*"| API["Spring Boot 3 API (:8080)"]
  Nginx --> Static["Static Pages & Assets"]
  API --> Sec["Spring Security + JWT + Rate Limiters"]
  API --> Engine["Workflow, Approval, SLA, Audit, Analytics & AI Modules"]
  Engine --> DB[("MySQL 8.4 + Flyway V1-V12")]
  Engine -.->|"Optional"| LLM["Gemini / OpenAI API"]
  Engine -.->|"Optional"| SMTP["SMTP Mail Server"]
```

For full details, see:
- [Docker & Compose Guide](DOCKER_GUIDE.md)
- [Production Deployment Guide](DEPLOYMENT.md)
- [MySQL Backup & Restore Guide](BACKUP_RESTORE.md)
- [Architecture Guide](docs/architecture.md)
- [Authentication & RBAC Guide](docs/authentication.md)
- [Organization, Department & User Management Guide](docs/organization-management.md)
- [Visual Workflow Builder & Configuration Guide](docs/workflow-builder.md)
- [Workflow Execution Engine Guide](docs/workflow-execution-engine.md)
- [Request Management & Task Inbox Guide](docs/request-task-management.md)
- [Approval Engine & Decision Processing Guide](docs/approval-engine.md)
- [SLA Management & Escalation Engine Guide](docs/sla-engine.md)
- [Notification System, Email Delivery & Audit Trail Guide](docs/notifications-and-audit.md)
- [Analytics & Business Intelligence Guide](docs/analytics-and-bi.md)
- [AI Workflow Copilot Guide](docs/ai-copilot.md)
- [Security & Quality Audit Report](SECURITY_AUDIT.md)
- [Testing & QA Guide](TESTING.md)
- [Final QA Report](QA_REPORT.md)
- [Live Demo Script](DEMO_GUIDE.md)
- [Interview Preparation Guide](INTERVIEW_PREP.md)
- [Resume & Portfolio Kit](RESUME_PORTFOLIO.md)
- [Database Design](docs/database-design.md)
- [API Conventions](docs/api-conventions.md)
- [Windows Local Setup Guide](docs/local-setup-windows.md)

---

## Tech Stack

- **Backend**: Java 21, Spring Boot 3.x, Spring Web, Spring Security (JWT + BCrypt), Spring Data JPA, Hibernate, Bean Validation, Spring Scheduler, Spring Mail, Maven
- **Database**: MySQL 8, Flyway Migrations
- **Frontend**: HTML5, CSS3, Bootstrap 5, Vanilla JavaScript, Chart.js, SVG Workflow Visualizer
- **Documentation & Testing**: Swagger/OpenAPI (`springdoc-openapi`), JUnit 5, MockMvc, Postman
- **AI Copilot**: Backend-only pluggable LLM integration with strict JSON schema validation and mandatory human review before publishing
- **Deployment (Later Phase)**: Docker & Docker Compose

---

## Repository Structure

```text
FlowForge/
├── backend/              # Java 21 + Spring Boot modular monolith (Phase 2+)
├── frontend/             # Multi-page SaaS web UI (Phase 1+)
├── docs/                 # Architecture, database, API, and setup documentation
├── .env.example          # Environment variable template (never commit .env)
├── .gitignore            # Git ignore rules
├── .gitattributes        # Line ending normalization
└── README.md             # Project overview and roadmap
```

---

## Security & AI Guardrails

- Passwords hashed with **BCrypt**; stateless **JWT** authentication
- Organization-level (`organization_id`) tenant data isolation on every query
- Server-side **Bean Validation** and strict **RBAC** enforcement
- Secrets stored strictly in environment variables (never committed to Git)
- AI Copilot **never** auto-publishes workflows, **never** executes arbitrary SQL, and **never** approves requests

---

## Development Roadmap

- [x] **Phase 0**: Repository initialization, architecture, database plan, API conventions & docs
- [x] **Phase 1**: UI design system & frontend shell
- [x] **Phase 2**: Spring Boot foundation & MySQL + Flyway setup (`V1` schema, `/api/v1/health`, Swagger)
- [x] **Phase 3**: Authentication & RBAC (Spring Security, BCrypt, stateless JWT + revocation, `/api/v1/auth/*`, `/api/v1/users/me`)
- [x] **Phase 4**: Organization, department & user management (Organizations, Departments, User Admin, Invitations, Tenant Isolation, Admin Dashboard)
- [x] **Phase 5**: Workflow creation, configuration, dynamic form builder, validation, versioning & templates
- [x] **Phase 6**: Workflow execution engine (`V5` schema, state machine, condition evaluator, `/api/v1/workflow-instances/*`, My Requests UI)
- [x] **Phase 7**: Request & task management (`V6` schema, request drafts & submission, concurrency-safe numbering, task inbox, claiming/reassignment, comments, live dashboard stats)
- [x] **Phase 8**: Approval engine (`V7` schema, `ANY_ONE`/`ALL_APPROVERS`/`SEQUENTIAL`/`PARALLEL` policies, approve/reject/send-back/delegate/request-info, resubmission & revisions, workflow advancement)
- [x] **Phase 9**: SLA engine, reminders & escalation (`V8` schema, SLA policies & priority overrides, pause/resume, Spring Scheduler, multi-level escalations, SLA Monitor & Overdue UI)
- [x] **Phase 10**: Notifications (in-app & email), notification preferences, reliable SMTP retry queue, and hash-chained audit logs (`V9`–`V10` schema, Notification Center, Notification Settings, Admin Audit Logs Dashboard & CSV export)
- [x] **Phase 11**: Advanced analytics & business intelligence dashboard (`V11` analytics indexes, 12 executive KPIs, request funnel, approval bottlenecks, workflow & department comparisons, SLA & workload analytics, rule-based insights, and streaming CSV exports)
- [x] **Phase 12**: AI workflow copilot (`V12` schema, configurable `gemini`/`openai`/`mock` provider abstraction, workflow generator/modifier/explainer, request summarization & task assist, AI analytics insights, multi-turn chat, rate limiting, prompt-injection/schema guardrails, and usage analytics)
- [x] **Phase 13**: Security hardening, comprehensive testing & bug fixing (auth brute-force rate limiting, HTTP security headers, error suppression, email header injection guard, notification URL validation, `SECURITY_AUDIT.md`, `TESTING.md`, and 62/62 passing backend tests)
- [x] **Phase 14**: Docker, deployment & production launch (`backend/Dockerfile`, `frontend/Dockerfile`, `nginx.conf`, `docker-compose.yml`, `application-prod.properties`, GitHub Actions CI, `DEPLOYMENT.md`, `DOCKER_GUIDE.md`, `BACKUP_RESTORE.md`)
- [x] **Phase 15**: Final QA, portfolio polish & interview preparation (`Phase15EndToEndJourneyTest`, `QA_REPORT.md`, `DEMO_GUIDE.md`, `INTERVIEW_PREP.md`, `RESUME_PORTFOLIO.md`)

---

## Backend Setup & Running Locally (Phase 2)

### Prerequisites
- **Java JDK 21** (`JAVA_HOME` configured)
- **MySQL Server 8.x** running locally on port `3306`
- **Maven Wrapper** (`backend/mvnw.cmd` on Windows / `backend/mvnw` on Linux/macOS) or Apache Maven 3.9+

### 1. Create the MySQL Database
Run in MySQL Workbench or MySQL CLI:

```sql
CREATE DATABASE IF NOT EXISTS flowforge_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;
```

*(Optional dedicated local user)*:
```sql
CREATE USER 'flowforge_user'@'localhost' IDENTIFIED BY 'your_strong_local_password';
GRANT ALL PRIVILEGES ON flowforge_db.* TO 'flowforge_user'@'localhost';
FLUSH PRIVILEGES;
```

### 2. Configure Environment Variables
Copy `.env.example` to `.env` (never commit `.env`) or export these variables in your PowerShell session before starting the backend:

```powershell
$env:DB_HOST = "localhost"
$env:DB_PORT = "3306"
$env:DB_NAME = "flowforge_db"
$env:DB_USERNAME = "flowforge_user"
$env:DB_PASSWORD = "your_strong_local_password"
$env:JWT_SECRET = "replace_with_your_own_random_32_plus_char_secret"
```

### 3. Run Tests & Start the Backend
```powershell
cd backend
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

On startup, Flyway automatically executes `V1__create_initial_schema.sql` (creating `organizations`, `departments`, `users`, `roles`, `user_roles` and seeding the 4 core roles).

### 4. Verify Endpoints
- **Health Check**: `GET http://localhost:8080/api/v1/health`
  ```json
  {
    "success": true,
    "message": "FlowForge backend is running",
    "data": {
      "status": "UP",
      "application": "FlowForge",
      "databaseStatus": "UP",
      "databaseProduct": "MySQL"
    }
  }
  ```
- **Swagger / OpenAPI UI** *(dev mode only)*: `http://localhost:8080/swagger-ui.html`

---

## Docker & Production Deployment

Run the full **MySQL 8.4 + Spring Boot + Nginx** stack with Docker Compose:

```bash
cp .env.example .env
# Edit .env with strong DB_PASSWORD, DB_ROOT_PASSWORD, and JWT_SECRET
docker compose up -d --build
```

- See [DOCKER_GUIDE.md](DOCKER_GUIDE.md) for container architecture and management commands.
- See [DEPLOYMENT.md](DEPLOYMENT.md) for hosting evaluation, HTTPS reverse-proxy setup, and production checklist.
- See [BACKUP_RESTORE.md](BACKUP_RESTORE.md) for MySQL backup and restore procedures.
- See [TESTING.md](TESTING.md) for automated backend, frontend, and manual E2E testing instructions.

---

## Screenshots

- Landing & Authentication (`index.html`, `pages/login.html`)
- Visual Workflow Builder & AI Copilot (`pages/workflow-builder.html`, `pages/ai-copilot.html`)
- Executive Analytics & SLA Monitor (`pages/analytics.html`, `pages/sla-monitor.html`)

*(Add production screenshots in `docs/screenshots/` as desired.)*

---

## Phase 16 — V2 Advanced Features

- **Workflow Versioning & Rollback** (`WorkflowVersion`, `/api/v1/workflows/{id}/versions/{v1}/compare/{v2}`, `/rollback/{versionNumber}`): Side-by-side step/transition/form diffs and non-destructive rollback to new published versions.
- **Template Marketplace** (`V18`, `/api/v1/workflow-templates`): Searchable public & organization-private workflow templates with tag/category filtering and one-click workflow creation.
- **Real-Time Collaboration (SSE)** (`/api/v1/notifications/stream`): Authenticated Server-Sent Events stream for instant task assignment & status notifications with automatic reconnection and polling fallback.
- **Secure Document Attachments** (`V19`, `/api/v1/requests/{requestId}/attachments`): Strict extension/MIME allowlist, 10 MB cap, private UUID storage (`nosniff`, `Content-Disposition: attachment`), and role/org-scoped download & deletion.
- **Smart Workflow Recommendations & UX Polish** (`/api/v1/analytics/recommendations`): Advisory, user-controlled bottleneck/SLA/rework recommendations, saved filter views on My Requests, and keyboard shortcuts (`?`, `/`, `g d`/`t`/`r`/`w`).

---

## Future Enhancements

- Distributed rate limiting via Redis for multi-replica horizontal scaling
- Cloud object storage adapter (S3 / GCS) for `FileStorageService` with optional antivirus scanning
- Live Testcontainers MySQL 8 CI integration tests alongside H2 fast suite
