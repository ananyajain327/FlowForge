/**
 * FlowForge SLA Monitor, Overdue Tasks & Policy Management Page (Phase 9)
 */
document.addEventListener("DOMContentLoaded", () => {
  const currentUser = window.FlowAuth?.getUser() || null;
  const roles = currentUser?.roles || [];
  if (!roles.includes("ADMIN") && !roles.includes("MANAGER")) {
    window.location.replace("dashboard.html");
    return;
  }

  window.FlowShell.init({
    activeId: "sla",
    pageTitle: "SLA Monitor"
  });

  const { escapeHtml, statusBadge, priorityBadge, formatDate } = window.FlowUI;
  const user = window.FlowAuth?.getUser() || null;
  const isAdmin = (user?.roles || []).includes("ADMIN");

  if (isAdmin) {
    document.getElementById("ff-sla-new-policy-btn")?.classList.remove("d-none");
  }

  function formatSec(sec) {
    const abs = Math.abs(sec || 0);
    const hrs = Math.floor(abs / 3600);
    const mins = Math.floor((abs % 3600) / 60);
    const label = hrs > 0 ? `${hrs}h ${mins}m` : `${mins}m`;
    return sec < 0 ? `Overdue by ${label}` : `${label} left`;
  }

  function renderBreakdown(hostId, items) {
    const host = document.getElementById(hostId);
    if (!host) return;
    if (!items || items.length === 0) {
      host.innerHTML = `<div class="p-3 small text-muted">No SLA records tracked yet.</div>`;
      return;
    }
    host.innerHTML = `
      <table class="table ff-table mb-0 small">
        <thead>
          <tr><th>Name</th><th class="text-end">Total</th><th class="text-end">Within SLA</th><th class="text-end">Breached / Overdue</th></tr>
        </thead>
        <tbody>
          ${items
            .map(
              (i) => `
            <tr>
              <td class="fw-semibold">${escapeHtml(i.label)}</td>
              <td class="text-end">${escapeHtml(i.totalCount)}</td>
              <td class="text-end text-success">${escapeHtml(i.withinSlaCount)}</td>
              <td class="text-end text-danger">${escapeHtml(i.breachedOrOverdueCount)}</td>
            </tr>
          `
            )
            .join("")}
        </tbody>
      </table>
    `;
  }

  async function loadDashboard() {
    try {
      const res = await window.FlowApi.getSlaDashboard();
      const d = res.data;
      document.getElementById("ff-sla-kpi-active").textContent = d.totalActive;
      document.getElementById("ff-sla-kpi-warnings").textContent = `${d.warningCount} approaching deadline`;
      document.getElementById("ff-sla-kpi-overdue").textContent = d.overdueCount;
      document.getElementById("ff-sla-kpi-paused").textContent = `${d.pausedCount} paused`;
      document.getElementById("ff-sla-kpi-compliance").textContent = `${d.complianceRatePercent}%`;
      document.getElementById("ff-sla-kpi-within").textContent = `${d.completedWithinSla} within SLA • ${d.breachedSla} breached`;
      document.getElementById("ff-sla-kpi-avg").textContent = `${d.averageCompletionMinutes} min`;
      document.getElementById("ff-sla-kpi-esc").textContent = `${d.escalationsToday} escalations today (${d.totalEscalations} total)`;

      renderBreakdown("ff-sla-dept-breakdown", d.byDepartment);
      renderBreakdown("ff-sla-wf-breakdown", d.byWorkflow);
    } catch (err) {
      const alertEl = document.getElementById("ff-sla-alert");
      if (alertEl) {
        alertEl.textContent = err.message || "Failed to load SLA dashboard (ADMIN or MANAGER role required).";
        alertEl.classList.remove("d-none");
      }
    }
  }

  async function loadFilters() {
    try {
      const [deptRes, wfRes] = await Promise.all([
        window.FlowApi.listDepartments({ page: 0, size: 50 }),
        window.FlowApi.listWorkflows({ page: 0, size: 50 })
      ]);
      const deptSel = document.getElementById("ff-od-dept");
      if (deptSel) {
        deptSel.innerHTML = '<option value="">All Departments</option>'
          + (deptRes.data?.items || []).map((d) => `<option value="${escapeHtml(d.id)}">${escapeHtml(d.name)}</option>`).join("");
      }
      const wfSel = document.getElementById("ff-od-wf");
      if (wfSel) {
        wfSel.innerHTML = '<option value="">All Workflows</option>'
          + (wfRes.data?.items || []).map((w) => `<option value="${escapeHtml(w.id)}">${escapeHtml(w.name)}</option>`).join("");
      }
    } catch {
      // Non-blocking
    }
  }

  async function loadOverdue() {
    const params = { page: 0, size: 25 };
    const dept = document.getElementById("ff-od-dept")?.value;
    const wf = document.getElementById("ff-od-wf")?.value;
    const prio = document.getElementById("ff-od-prio")?.value;
    const esc = document.getElementById("ff-od-esc")?.value;
    if (dept) params.departmentId = dept;
    if (wf) params.workflowId = wf;
    if (prio) params.priority = prio;
    if (esc) params.minEscalationLevel = esc;

    try {
      const res = await window.FlowApi.listOverdueSlas(params);
      const items = res.data?.items || [];
      const tbody = document.getElementById("ff-od-tbody");
      const empty = document.getElementById("ff-od-empty");
      if (!tbody) return;
      if (items.length === 0) {
        tbody.innerHTML = "";
        empty?.classList.remove("d-none");
        if (empty) empty.innerHTML = `<div class="text-center text-muted small">No overdue tasks found.</div>`;
        return;
      }
      empty?.classList.add("d-none");
      tbody.innerHTML = items
        .map(
          (r) => `
        <tr>
          <td>
            <div class="fw-semibold small"><code>${escapeHtml(r.taskNumber)}</code></div>
            <div class="small text-muted">${escapeHtml(r.taskTitle)}</div>
          </td>
          <td class="small">${escapeHtml(r.workflowName)} • ${escapeHtml(r.stepName)}</td>
          <td class="small">${escapeHtml(r.assignedUserName || "Unassigned")}</td>
          <td>${priorityBadge(r.taskPriority)}</td>
          <td class="small text-danger fw-semibold">${escapeHtml(formatSec(r.remainingSeconds))}</td>
          <td><span class="ff-badge ff-badge-warning">Level ${escapeHtml(r.currentEscalationLevel)}</span></td>
          <td><a href="task-detail.html?id=${encodeURIComponent(r.taskId)}" class="ff-btn ff-btn-outline ff-btn-sm">Open</a></td>
        </tr>
      `
        )
        .join("");
    } catch {
      // Handled by dashboard alert
    }
  }

  async function loadActive() {
    try {
      const res = await window.FlowApi.listActiveSlas({ page: 0, size: 25 });
      const items = res.data?.items || [];
      const tbody = document.getElementById("ff-act-tbody");
      if (!tbody) return;
      tbody.innerHTML = items.length === 0
        ? `<tr><td colspan="6" class="text-center text-muted small py-3">No active SLAs.</td></tr>`
        : items
            .map(
              (r) => `
          <tr>
            <td class="small"><code>${escapeHtml(r.taskNumber)}</code> — ${escapeHtml(r.taskTitle)}</td>
            <td class="small">${escapeHtml(r.workflowName)}</td>
            <td>${statusBadge(r.status)}</td>
            <td class="small">${escapeHtml(formatDate(r.dueAt))}</td>
            <td class="small ${r.overdue ? "text-danger fw-semibold" : "text-secondary"}">${escapeHtml(formatSec(r.remainingSeconds))}</td>
            <td><a href="task-detail.html?id=${encodeURIComponent(r.taskId)}" class="ff-btn ff-btn-outline ff-btn-sm">Inspect</a></td>
          </tr>
        `
            )
            .join("");
    } catch {
      // Handled
    }
  }

  async function loadEscalations() {
    try {
      const res = await window.FlowApi.listEscalations({ page: 0, size: 25 });
      const items = res.data?.items || [];
      const tbody = document.getElementById("ff-esc-tbody");
      if (!tbody) return;
      tbody.innerHTML = items.length === 0
        ? `<tr><td colspan="6" class="text-center text-muted small py-3">No escalations recorded yet.</td></tr>`
        : items
            .map(
              (e) => `
          <tr>
            <td class="small"><code>${escapeHtml(e.taskNumber)}</code> — ${escapeHtml(e.taskTitle)}</td>
            <td><span class="ff-badge ff-badge-danger">Level ${escapeHtml(e.escalationLevel)}</span></td>
            <td class="small">${escapeHtml(e.targetType)}</td>
            <td class="small">${escapeHtml(e.targetUserName || "N/A")}</td>
            <td class="small text-secondary">${escapeHtml(e.notes || "—")}</td>
            <td class="small text-nowrap">${escapeHtml(formatDate(e.escalatedAt))}</td>
          </tr>
        `
            )
            .join("");
    } catch {
      // Handled
    }
  }

  async function loadPolicies() {
    try {
      const res = await window.FlowApi.listSlaPolicies({ page: 0, size: 25 });
      const items = res.data?.items || [];
      const tbody = document.getElementById("ff-pol-tbody");
      if (!tbody) return;
      tbody.innerHTML = items.length === 0
        ? `<tr><td colspan="7" class="text-center text-muted small py-3">No SLA policies configured yet.</td></tr>`
        : items
            .map(
              (p) => `
          <tr>
            <td>
              <div class="fw-semibold small">${escapeHtml(p.name)}</div>
              <div class="text-muted" style="font-size: 0.75rem;">${escapeHtml(p.description || "")}</div>
            </td>
            <td class="small">${escapeHtml(p.workflowName || "Organization-wide")}${p.workflowStepName ? ` / ${escapeHtml(p.workflowStepName)}` : ""}</td>
            <td class="small">${escapeHtml(p.durationValue)} ${escapeHtml(p.durationUnit)}</td>
            <td class="small">${escapeHtml(p.warningThresholdPercent)}%</td>
            <td class="small">${escapeHtml((p.escalationRules || []).length)} rule(s)</td>
            <td>${statusBadge(p.active ? "ACTIVE" : "INACTIVE")}</td>
            <td>
              ${
                isAdmin
                  ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-pol-toggle" data-id="${escapeHtml(p.id)}" data-active="${!p.active}">${p.active ? "Disable" : "Enable"}</button>`
                  : "—"
              }
            </td>
          </tr>
        `
            )
            .join("");

      tbody.querySelectorAll(".ff-pol-toggle").forEach((btn) => {
        btn.addEventListener("click", async () => {
          try {
            await window.FlowApi.updateSlaPolicyStatus(btn.dataset.id, btn.dataset.active === "true");
            window.FlowUI.toast("SLA policy status updated.", "success");
            await loadPolicies();
          } catch (err) {
            window.FlowUI.toast(err.message || "Could not update policy.", "danger");
          }
        });
      });
    } catch {
      // Handled
    }
  }

  document.getElementById("ff-sla-new-policy-btn")?.addEventListener("click", async () => {
    let wfOptions = '<option value="">Organization-wide (All Workflows)</option>';
    try {
      const wfRes = await window.FlowApi.listWorkflows({ page: 0, size: 50 });
      wfOptions += (wfRes.data?.items || [])
        .map((w) => `<option value="${escapeHtml(w.id)}">${escapeHtml(w.name)}</option>`)
        .join("");
    } catch {
      // ignore
    }

    window.FlowUI.openModal({
      title: "Create SLA Policy",
      bodyHtml: `
        <div class="mb-2">
          <label class="ff-form-label">Policy Name <span class="text-danger">*</span></label>
          <input type="text" id="ff-pol-name" class="form-control ff-form-control" placeholder="e.g. Standard 24h Approval SLA" required>
        </div>
        <div class="mb-2">
          <label class="ff-form-label">Workflow Scope</label>
          <select id="ff-pol-wf" class="form-select ff-form-select">${wfOptions}</select>
        </div>
        <div class="row g-2 mb-2">
          <div class="col-4">
            <label class="ff-form-label">Duration</label>
            <input type="number" id="ff-pol-dur" class="form-control ff-form-control" value="24" min="1">
          </div>
          <div class="col-4">
            <label class="ff-form-label">Unit</label>
            <select id="ff-pol-unit" class="form-select ff-form-select">
              <option value="MINUTES">Minutes</option>
              <option value="HOURS" selected>Hours</option>
              <option value="DAYS">Days</option>
            </select>
          </div>
          <div class="col-4">
            <label class="ff-form-label">Warning %</label>
            <input type="number" id="ff-pol-warn" class="form-control ff-form-control" value="75" min="1" max="99">
          </div>
        </div>
        <div class="mb-2">
          <label class="ff-form-label">Level 1 Escalation Target (after 2h overdue)</label>
          <select id="ff-pol-esc-target" class="form-select ff-form-select">
            <option value="ASSIGNED_MANAGER">Assigned Manager</option>
            <option value="DEPARTMENT_HEAD">Department Head</option>
            <option value="WORKFLOW_ADMIN">Workflow Administrator</option>
          </select>
        </div>
      `,
      confirmLabel: "Create Policy",
      onConfirm: async (modal) => {
        const name = document.getElementById("ff-pol-name").value.trim();
        if (!name) {
          window.FlowUI.toast("Policy name is required.", "warning");
          return;
        }
        try {
          await window.FlowApi.createSlaPolicy({
            name,
            workflowId: document.getElementById("ff-pol-wf").value || null,
            durationValue: Number(document.getElementById("ff-pol-dur").value || 24),
            durationUnit: document.getElementById("ff-pol-unit").value,
            warningThresholdPercent: Number(document.getElementById("ff-pol-warn").value || 75),
            escalationEnabled: true,
            maxEscalationLevel: 3,
            active: true,
            escalationRules: [
              {
                escalationLevel: 1,
                delayAfterDeadlineMinutes: 120,
                targetType: document.getElementById("ff-pol-esc-target").value,
                reassignTask: false
              }
            ]
          });
          modal.hide();
          window.FlowUI.toast("SLA policy created.", "success");
          await loadPolicies();
        } catch (err) {
          window.FlowUI.toast(err.message || "Failed to create SLA policy.", "danger");
        }
      }
    });
  });

  ["ff-od-dept", "ff-od-wf", "ff-od-prio", "ff-od-esc"].forEach((id) => {
    document.getElementById(id)?.addEventListener("change", loadOverdue);
  });

  document.getElementById("ff-sla-refresh-btn")?.addEventListener("click", () => {
    loadDashboard();
    loadOverdue();
    loadActive();
    loadEscalations();
    loadPolicies();
  });

  loadFilters();
  loadDashboard();
  loadOverdue();
  loadActive();
  loadEscalations();
  loadPolicies();
});
