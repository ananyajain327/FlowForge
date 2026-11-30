/**
 * FlowForge Module Preview Shell (Phase 1)
 * Prevents broken sidebar links by displaying honest phase roadmap status for upcoming modules.
 */
document.addEventListener("DOMContentLoaded", () => {
  const MODULES = {
    workflows: {
      activeId: "workflows",
      title: "Workflow Builder & Templates",
      phase: "Phase 5",
      summary: "Create, configure, version, duplicate, archive, and visualize approval workflows with an interactive SVG canvas."
    },
    requests: {
      activeId: "requests",
      title: "My Requests",
      phase: "Phase 7",
      summary: "Submit dynamic workflow forms, upload attachments, track real-time step progress, and view approval timelines."
    },
    tasks: {
      activeId: "tasks",
      title: "Task Inbox",
      phase: "Phase 7 & Phase 8",
      summary: "Review assigned approvals, filter overdue tasks, reassign workload (Managers), and record Approve/Reject/Changes decisions."
    },
    sla: {
      activeId: "sla",
      title: "SLA Monitor & Escalations",
      phase: "Phase 9",
      summary: "Configure target deadlines, automated reminders, breach alerts, and role-based escalation rules."
    },
    analytics: {
      activeId: "analytics",
      title: "Analytics & Reporting",
      phase: "Phase 11",
      summary: "Visualize SLA compliance, turnaround time, department performance, and approver workload with Chart.js."
    },
    audit: {
      activeId: "audit",
      title: "Audit Logs",
      phase: "Phase 10 & Phase 13",
      summary: "Inspect immutable security and workflow event history, enhanced with hash-chain integrity in Phase 13."
    },
    ai: {
      activeId: "ai",
      title: "AI Workflow Copilot",
      phase: "Phase 12",
      summary: "Generate structured workflow drafts from natural-language prompts via a secure backend-only LLM provider with mandatory human review."
    },
    users: {
      activeId: "users",
      title: "Users, Roles & Departments",
      phase: "Phase 4",
      summary: "Manage organization departments, activate/deactivate accounts, and assign ADMIN, MANAGER, APPROVER, and REQUESTER roles."
    },
    notifications: {
      activeId: "dashboard",
      title: "Notification Center",
      phase: "Phase 10",
      summary: "View in-app alerts, mark items read, and manage email/reminder notification preferences."
    },
    settings: {
      activeId: "dashboard",
      title: "User Settings",
      phase: "Phase 4 & Phase 10",
      summary: "Update profile details, password, and notification preferences."
    }
  };

  const params = new URLSearchParams(window.location.search);
  const key = params.get("module") || "workflows";
  if (key === "workflows") {
    window.location.replace("workflows.html");
    return;
  }
  if (key === "users") {
    window.location.replace("users.html");
    return;
  }
  if (key === "settings") {
    window.location.replace("profile.html");
    return;
  }
  const mod = MODULES[key] || MODULES.workflows;

  window.FlowShell.init({
    activeId: mod.activeId,
    pageTitle: mod.title
  });

  const host = document.getElementById("ff-module-preview-host");
  if (host) {
    const { escapeHtml, renderEmptyState } = window.FlowUI;
    host.innerHTML = `
      <div class="ff-card">
        <div class="ff-card-header">
          <div>
            <h2 class="ff-card-title">${escapeHtml(mod.title)}</h2>
            <div class="small text-secondary mt-1">${escapeHtml(mod.summary)}</div>
          </div>
          <span class="ff-badge ff-badge-blue">Scheduled: ${escapeHtml(mod.phase)}</span>
        </div>
        <div class="ff-card-body">
          ${renderEmptyState({
            title: `${mod.title} connects in ${mod.phase}`,
            description:
              "We are building FlowForge phase-by-phase. Phase 1 provides the verified UI shell and navigation without fake backend functionality.",
            actionHtml: `
              <div class="d-flex flex-wrap justify-content-center gap-2">
                <a href="dashboard.html" class="ff-btn ff-btn-primary ff-btn-sm">Back to Dashboard Preview</a>
                <a href="components.html" class="ff-btn ff-btn-outline ff-btn-sm">Explore UI Design System</a>
              </div>
            `
          })}
        </div>
      </div>
    `;
  }
});
