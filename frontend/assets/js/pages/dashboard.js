/**
 * FlowForge Workspace & Admin Dashboard (Phase 4)
 * Connects dashboard metrics strictly to real backend APIs without fabricated stats.
 */
document.addEventListener("DOMContentLoaded", () => {
  window.FlowShell.init({
    activeId: "dashboard",
    pageTitle: "Workspace Dashboard"
  });

  const { escapeHtml, statusBadge, renderEmptyState } = window.FlowUI;
  let deptChartInstance = null;
  let roleChartInstance = null;

  function showError(message) {
    const el = document.getElementById("ff-dash-error");
    if (!el) return;
    if (!message) {
      el.classList.add("d-none");
      el.textContent = "";
      return;
    }
    el.textContent = message;
    el.classList.remove("d-none");
  }

  async function renderAuditNotice() {
    const host = document.getElementById("ff-audit-placeholder");
    if (!host) return;
    const user = window.FlowAuth?.getUser();
    const isAdmin = (user?.roles || []).includes("ADMIN");
    if (!isAdmin || !window.FlowApi?.getAuditStatistics) {
      host.innerHTML = renderEmptyState({
        title: "Notification Center & Activity",
        description: "View your real-time task, approval, and SLA alerts in the Notification Center.",
        actionHtml: `<a href="notifications.html" class="ff-btn ff-btn-outline ff-btn-sm">Open Notifications</a>`
      });
      return;
    }
    try {
      const res = await window.FlowApi.getAuditStatistics();
      const recent = res?.data?.recentEvents || [];
      if (recent.length === 0) {
        host.innerHTML = renderEmptyState({
          title: "No Audit Events Yet",
          description: "Actions across authentication, workflows, requests, approvals, and SLAs appear here automatically.",
          actionHtml: `<a href="audit-logs.html" class="ff-btn ff-btn-outline ff-btn-sm">Open Audit Logs</a>`
        });
        return;
      }
      host.innerHTML = `
        <div class="list-group list-group-flush">
          ${recent.slice(0, 5).map((e) => `
            <div class="list-group-item px-0 d-flex justify-content-between align-items-center">
              <div>
                <span class="badge bg-light text-dark border me-1">${escapeHtml(e.action)}</span>
                <span class="small fw-semibold">${escapeHtml(e.actorName || "SYSTEM")}</span>
                <span class="small text-muted">• ${escapeHtml(e.entityDisplay || e.entityType)}</span>
              </div>
              <span class="small text-muted">${escapeHtml(new Date(e.createdAt).toLocaleTimeString())}</span>
            </div>
          `).join("")}
        </div>
        <div class="mt-2 text-end">
          <a href="audit-logs.html" class="small fw-semibold text-decoration-none">View Full Audit Trail →</a>
        </div>
      `;
    } catch {
      host.innerHTML = renderEmptyState({
        title: "Audit Trail Available",
        description: "Open the Audit Logs dashboard to inspect security and workflow history.",
        actionHtml: `<a href="audit-logs.html" class="ff-btn ff-btn-outline ff-btn-sm">Open Audit Logs</a>`
      });
    }
  }

  function renderQuickLinks(isAdmin, isManager) {
    const host = document.getElementById("ff-dash-quick-links");
    if (!host) return;
    const links = [
      { label: "Workflows & Start Request", href: "workflows.html", show: true },
      { label: "My Requests", href: "my-requests.html", show: true },
      { label: "Task Inbox", href: "tasks.html", show: true },
      { label: "My Profile", href: "profile.html", show: true },
      { label: isAdmin ? "Organization Settings" : "Organization Overview", href: "organization.html", show: true },
      { label: "Departments Directory", href: "departments.html", show: true },
      { label: "Manage Users", href: "users.html", show: isAdmin || isManager },
      { label: "Manage Invitations", href: "invitations.html", show: isAdmin },
      { label: "Notifications", href: "notifications.html", show: true },
      { label: "Audit Logs", href: "audit-logs.html", show: isAdmin }
    ];
    host.innerHTML = links
      .filter((item) => item.show)
      .map(
        (item) => `
        <a href="${escapeHtml(item.href)}" class="ff-btn ff-btn-outline justify-content-between">
          <span>${escapeHtml(item.label)}</span>
          <span>→</span>
        </a>
      `
      )
      .join("");
  }

  function renderBreakdownTable(hostId, items, labelKey, countLabel) {
    const host = document.getElementById(hostId);
    if (!host) return;
    if (!items || items.length === 0) {
      host.innerHTML = `<div class="small text-muted text-center py-2">No records available yet.</div>`;
      return;
    }
    const total = items.reduce((acc, item) => acc + (item.count || 0), 0) || 1;
    host.innerHTML = `
      <div class="table-responsive">
        <table class="ff-table">
          <thead>
            <tr>
              <th>${escapeHtml(countLabel)}</th>
              <th class="text-end">Users</th>
              <th style="width: 35%;">Share</th>
            </tr>
          </thead>
          <tbody>
            ${items
              .map((item) => {
                const label = item[labelKey];
                const pct = Math.round(((item.count || 0) / total) * 100);
                return `
                <tr>
                  <td class="fw-semibold">${escapeHtml(label)}</td>
                  <td class="text-end">${escapeHtml(item.count)}</td>
                  <td>
                    <div class="progress" style="height: 8px;">
                      <div class="progress-bar" role="progressbar" style="width: ${pct}%; background-color: #0D9488;" aria-valuenow="${pct}" aria-valuemin="0" aria-valuemax="100"></div>
                    </div>
                  </td>
                </tr>
              `;
              })
              .join("")}
          </tbody>
        </table>
      </div>
    `;
  }

  function renderCharts(dashboard) {
    const deptCanvas = document.getElementById("ff-dept-chart");
    const roleCanvas = document.getElementById("ff-role-chart");
    const deptWrap = document.getElementById("ff-dept-chart-wrap");
    const roleWrap = document.getElementById("ff-role-chart-wrap");

    if (!window.Chart) {
      deptWrap?.classList.add("d-none");
      roleWrap?.classList.add("d-none");
      return;
    }

    if (deptChartInstance) {
      deptChartInstance.destroy();
      deptChartInstance = null;
    }
    if (roleChartInstance) {
      roleChartInstance.destroy();
      roleChartInstance = null;
    }

    const deptItems = dashboard.usersByDepartment || [];
    if (deptCanvas && deptItems.length > 0) {
      deptWrap?.classList.remove("d-none");
      deptChartInstance = new window.Chart(deptCanvas, {
        type: "bar",
        data: {
          labels: deptItems.map((d) => d.departmentName),
          datasets: [
            {
              label: "Users",
              data: deptItems.map((d) => d.count),
              backgroundColor: "#0D9488",
              borderRadius: 6
            }
          ]
        },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          plugins: { legend: { display: false } },
          scales: { y: { beginAtZero: true, ticks: { precision: 0 } } }
        }
      });
    } else {
      deptWrap?.classList.add("d-none");
    }

    const roleItems = dashboard.usersByRole || [];
    if (roleCanvas && roleItems.length > 0) {
      roleWrap?.classList.remove("d-none");
      roleChartInstance = new window.Chart(roleCanvas, {
        type: "doughnut",
        data: {
          labels: roleItems.map((r) => r.role),
          datasets: [
            {
              data: roleItems.map((r) => r.count),
              backgroundColor: ["#0D9488", "#0284C7", "#059669", "#D97706"]
            }
          ]
        },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          plugins: { legend: { position: "bottom" } }
        }
      });
    } else {
      roleWrap?.classList.add("d-none");
    }
  }

  async function loadAdminDashboard() {
    document.getElementById("ff-admin-dashboard")?.classList.remove("d-none");
    document.getElementById("ff-member-dashboard")?.classList.add("d-none");
    document.getElementById("ff-dash-heading").textContent = "Organization Admin Dashboard";
    document.getElementById("ff-dash-subtitle").textContent =
      "Real-time organization user, department, and invitation metrics.";

    const res = await window.FlowApi.getMyOrganizationDashboard();
    const d = res.data;

    document.getElementById("ff-kpi-total-users").textContent = d.totalUsers;
    document.getElementById("ff-kpi-total-users-sub").textContent = `${d.organizationName}`;
    document.getElementById("ff-kpi-active-users").textContent = d.activeUsers;
    document.getElementById("ff-kpi-active-users-sub").textContent = `${d.inactiveUsers} inactive account(s)`;
    document.getElementById("ff-kpi-pending-invites").textContent = d.pendingInvitations;
    document.getElementById("ff-kpi-total-depts").textContent = d.totalDepartments;
    document.getElementById("ff-kpi-total-depts-sub").textContent = `${d.activeDepartments} active`;

    renderBreakdownTable("ff-dept-breakdown", d.usersByDepartment, "departmentName", "Department");
    renderBreakdownTable("ff-role-breakdown", d.usersByRole, "role", "Role");
    renderCharts(d);
  }

  async function loadMemberDashboard() {
    document.getElementById("ff-admin-dashboard")?.classList.add("d-none");
    document.getElementById("ff-member-dashboard")?.classList.remove("d-none");
    document.getElementById("ff-dash-heading").textContent = "Workspace Overview";
    document.getElementById("ff-dash-subtitle").textContent =
      "Your organization membership, department assignment, and directory.";

    const [profileRes, orgRes, deptRes] = await Promise.all([
      window.FlowApi.getCurrentUser(),
      window.FlowApi.getMyOrganization(),
      window.FlowApi.listDepartments({ page: 0, size: 6 })
    ]);

    const me = profileRes.data;
    const org = orgRes.data;
    const depts = deptRes.data?.items || [];

    const orgStatusHost = document.getElementById("ff-member-org-status");
    if (orgStatusHost) {
      orgStatusHost.innerHTML = statusBadge(org.status);
    }

    const summaryBody = document.getElementById("ff-member-summary-body");
    if (summaryBody) {
      summaryBody.innerHTML = `
        <dl class="row small mb-0">
          <dt class="col-sm-4 text-muted">Organization</dt>
          <dd class="col-sm-8 fw-semibold">${escapeHtml(org.name)} <span class="text-muted">(${escapeHtml(org.slug)})</span></dd>
          <dt class="col-sm-4 text-muted">Your Name</dt>
          <dd class="col-sm-8">${escapeHtml(me.fullName)}</dd>
          <dt class="col-sm-4 text-muted">Department</dt>
          <dd class="col-sm-8">${escapeHtml(me.departmentName || "Unassigned")}</dd>
          <dt class="col-sm-4 text-muted">Assigned Roles</dt>
          <dd class="col-sm-8">${(me.roles || []).map((r) => `<span class="ff-badge ff-badge-teal me-1">${escapeHtml(r)}</span>`).join("")}</dd>
        </dl>
      `;
    }

    const deptsBody = document.getElementById("ff-member-depts-body");
    if (deptsBody) {
      if (depts.length === 0) {
        deptsBody.innerHTML = `<div class="small text-muted">No departments configured in this organization yet.</div>`;
      } else {
        deptsBody.innerHTML = `
          <ul class="list-group list-group-flush">
            ${depts
              .map(
                (dept) => `
              <li class="list-group-item px-0 d-flex justify-content-between align-items-center">
                <div>
                  <div class="fw-semibold small">${escapeHtml(dept.name)}</div>
                  <div class="text-muted" style="font-size: 0.78rem;">${escapeHtml(dept.code)} • ${escapeHtml(dept.userCount)} member(s)</div>
                </div>
                ${statusBadge(dept.status)}
              </li>
            `
              )
              .join("")}
          </ul>
        `;
      }
    }
  }

  async function loadRequestAndTaskOverview(isAdmin, isManager) {
    const orgWide = isAdmin || isManager;
    try {
      const [reqStatsRes, taskStatsRes, recentReqRes, recentTaskRes] = await Promise.all([
        window.FlowApi.getRequestStats(orgWide),
        window.FlowApi.getTaskStats(),
        window.FlowApi.listRequests({ page: 0, size: 5, sortBy: "createdAt", sortDir: "desc" }),
        window.FlowApi.getMyTaskInbox({ page: 0, size: 5, sortBy: "createdAt", sortDir: "desc" })
      ]);

      const rs = reqStatsRes.data;
      const ts = taskStatsRes.data;

      document.getElementById("ff-req-kpi-label").textContent = orgWide ? "Organization Requests" : "My Requests";
      document.getElementById("ff-req-kpi-total").textContent = rs.totalRequests;
      document.getElementById("ff-req-kpi-sub").textContent = `${rs.draftRequests} draft • ${rs.rejectedRequests} rejected`;
      document.getElementById("ff-req-kpi-pending").textContent = rs.pendingRequests;
      document.getElementById("ff-req-kpi-completed").textContent = `${rs.completedRequests} completed`;

      document.getElementById("ff-dash-task-pending").textContent = ts.myAssignedPending + ts.myInProgress;
      document.getElementById("ff-dash-task-unassigned").textContent = `${ts.eligibleUnassigned} eligible unassigned`;
      document.getElementById("ff-dash-task-overdue").textContent = ts.overdueOpen;
      document.getElementById("ff-dash-task-high").textContent = `${ts.highPriorityOpen} high/urgent`;

      const reqHost = document.getElementById("ff-dash-recent-requests");
      const reqItems = recentReqRes.data?.items || [];
      if (reqHost) {
        reqHost.innerHTML = reqItems.length === 0
          ? `<div class="small text-muted">No requests submitted yet.</div>`
          : reqItems
              .map(
                (r) => `
              <a href="request-detail.html?requestId=${encodeURIComponent(r.id)}" class="d-flex justify-content-between align-items-center p-2 mb-2 rounded border text-decoration-none bg-light">
                <div class="text-truncate me-2">
                  <div class="fw-semibold small text-dark text-truncate">${escapeHtml(r.requestNumber)} — ${escapeHtml(r.title)}</div>
                  <div class="text-muted" style="font-size: 0.75rem;">${escapeHtml(r.workflowName)}</div>
                </div>
                ${statusBadge(r.status)}
              </a>
            `
              )
              .join("");
      }

      const taskHost = document.getElementById("ff-dash-recent-tasks");
      const taskItems = recentTaskRes.data?.items || [];
      if (taskHost) {
        taskHost.innerHTML = taskItems.length === 0
          ? `<div class="small text-muted">Your task inbox is clear.</div>`
          : taskItems
              .map(
                (t) => `
              <a href="task-detail.html?id=${encodeURIComponent(t.id)}" class="d-flex justify-content-between align-items-center p-2 mb-2 rounded border text-decoration-none bg-light">
                <div class="text-truncate me-2">
                  <div class="fw-semibold small text-dark text-truncate">${escapeHtml(t.taskNumber)} — ${escapeHtml(t.title)}</div>
                  <div class="text-muted" style="font-size: 0.75rem;">${escapeHtml(t.workflowName)}</div>
                </div>
                ${statusBadge(t.status)}
              </a>
            `
              )
              .join("");
      }
    } catch {
      // Non-blocking if stats fail
    }
  }

  async function refreshDashboard() {
    showError("");
    try {
      const meRes = await window.FlowApi.getCurrentUser();
      const me = meRes.data;
      window.FlowAuth.setUser(me);

      const roles = me?.roles || [];
      const isAdmin = roles.includes("ADMIN");
      const isManager = roles.includes("MANAGER");

      renderQuickLinks(isAdmin, isManager);
      renderAuditNotice();

      if (isAdmin) {
        await loadAdminDashboard();
      } else {
        await loadMemberDashboard();
      }
      await loadRequestAndTaskOverview(isAdmin, isManager);
    } catch (err) {
      showError(err.message || "Could not load dashboard metrics from the backend.");
    }
  }

  document.getElementById("ff-refresh-dashboard-btn")?.addEventListener("click", async (e) => {
    const btn = e.currentTarget;
    window.FlowUI.setButtonLoading(btn, true, "Refreshing...");
    try {
      await refreshDashboard();
      window.FlowUI.toast("Dashboard refreshed.", "success");
    } finally {
      window.FlowUI.setButtonLoading(btn, false);
    }
  });

  document.getElementById("ff-check-health-btn")?.addEventListener("click", async (e) => {
    const btn = e.currentTarget;
    window.FlowUI.setButtonLoading(btn, true, "Checking...");
    try {
      const res = await window.FlowApi.checkHealth();
      const dbStatus = res?.data?.databaseStatus || "UNKNOWN";
      const dbProduct = res?.data?.databaseProduct || "DB";
      window.FlowUI.toast(`${res.message} (${dbProduct}: ${dbStatus})`, "success", "Backend Connected");
    } catch (err) {
      window.FlowUI.toast(
        `Backend unreachable (${err.message}).`,
        "warning",
        "Backend Offline"
      );
    } finally {
      window.FlowUI.setButtonLoading(btn, false);
    }
  });

  refreshDashboard();
});
