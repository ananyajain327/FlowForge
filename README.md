# FlowForge

**Configurable Workflow Automation & SLA Management Platform**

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

```text
Frontend (HTML5 + CSS3 + Bootstrap 5 + Vanilla JS + Chart.js + SVG)
   │
   ▼  REST API (JSON + JWT Bearer Auth)
Backend (Java 21 + Spring Boot 3.x)
   ├── Controller Layer  -> HTTP routing, DTO validation, role checks
   ├── Service Layer     -> Business rules, workflow engine, @Transactional boundaries
   ├── Repository Layer  -> Spring Data JPA parameterized persistence
   └── Flyway + MySQL 8  -> Versioned relational database schema
```

For full details, see:
- [Architecture Guide](docs/architecture.md)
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
- [ ] **Phase 1**: UI design system & frontend shell
- [ ] **Phase 2**: Spring Boot foundation & MySQL + Flyway setup
- [ ] **Phase 3**: Authentication & RBAC
- [ ] **Phase 4**: Organization, department & user management
- [ ] **Phase 5**: Workflow creation, configuration & SVG visualizer
- [ ] **Phase 6**: Workflow execution engine
- [ ] **Phase 7**: Request & task management
- [ ] **Phase 8**: Approval engine
- [ ] **Phase 9**: SLA engine, reminders & escalation
- [ ] **Phase 10**: Notifications (in-app & email) & audit logs
- [ ] **Phase 11**: Analytics & reporting dashboards
- [ ] **Phase 12**: AI workflow copilot
- [ ] **Phase 13**: Advanced features (parallel approvals, hash-chained audit logs, AI summaries)
- [ ] **Phase 14**: Testing & security hardening
- [ ] **Phase 15**: Docker deployment & final documentation
