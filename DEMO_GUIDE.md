# FlowForge — Live Project Demonstration Script

Use this 10-step walkthrough for portfolio demos, college evaluations, or technical interviews.

---

## Pre-Demo Setup
- Ensure backend (`http://localhost:8080`) and frontend (`http://127.0.0.1:5500` or Docker `http://localhost`) are running.
- On a fresh database with zero admins, create the first `ADMIN` via `POST /api/v1/auth/bootstrap-admin` (or set `BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` in `.env`), then invite/create **Requester** and **Approver** accounts in the Admin UI (`pages/invitations.html`).

---

## 10-Step Demo Flow

1. **Login as Admin (`pages/login.html`)**:
   - Sign in as `ADMIN`. Show the Dashboard (`pages/dashboard.html`) with live organization metrics and recent activity.
2. **Create a Workflow (`pages/workflows.html` -> `pages/workflow-builder.html`)**:
   - Click **New Workflow** (e.g., *Student Leave Approval*), or open **AI Copilot** (`pages/ai-copilot.html`) / **AI Generate / Modify** inside the builder to generate a structured draft from natural language.
3. **Configure Approval Steps, Conditions & Dynamic Form**:
   - Show the **Visual Flow & Steps** tab (`START -> Faculty Mentor Approval -> Condition (days > 3) -> HOD Approval -> END`), **Form Builder** tab, and **Settings & SLA** tab (`48h` target, `12h` warning).
4. **Validate & Publish**:
   - Click **Validate** (server-side `WorkflowValidationService` checks graph reachability, cycle safety, and condition fields), then click **Publish** (creates immutable `v1` snapshot).
5. **Submit a Request as Requester (`pages/my-requests.html`)**:
   - Log in as `REQUESTER`, select the published workflow, fill the dynamically rendered form, and click **Submit Request**.
   - Open `pages/request-detail.html` to show the live timeline and **AI Summary**.
6. **Process the Request as Approver (`pages/tasks.html` -> `pages/task-detail.html`)**:
   - Log in as `APPROVER`, open **Task Inbox**, click the assigned task, inspect **AI Assist** (advisory checklist), and click **Approve** (or demonstrate **Send Back** / **Delegate**).
7. **Show SLA Tracking & Notifications (`pages/sla.html`, `pages/notifications.html`)**:
   - Open **SLA Monitor** to show active/warning/overdue SLA tracking and escalation policies.
   - Click the topbar **Bell Icon** / **Notifications** page to show real-time event-driven notifications.
8. **Open Audit History (`pages/audit-logs.html`)**:
   - Log in as `ADMIN`, open **Audit Logs**, filter by action/entity, click **Verify Chain Integrity** (SHA-256 hash chain), and demonstrate **Export CSV**.
9. **Demonstrate Analytics (`pages/analytics.html`)**:
   - Show the 12 Executive KPIs, Request Funnel, Approval Bottlenecks, Department/Workflow charts, and **Ask AI about Analytics**.
10. **Highlight AI Copilot Guardrails (`pages/ai-copilot.html`)**:
    - Generate a workflow draft, show **Mock Dev Mode** badge (if no external key is set) or live provider output, and emphasize that AI **never** auto-publishes workflows or auto-approves tasks.
