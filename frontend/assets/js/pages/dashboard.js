/**
 * FlowForge Dashboard Shell Preview (Phase 1)
 * Uses mock sample data solely to demonstrate table filtering, empty states, loading skeletons, and modals.
 */
document.addEventListener("DOMContentLoaded", () => {
  const SAMPLE_REQUESTS = [
    {
      code: "REQ-2026-0142",
      title: "Robotics Lab Equipment Purchase",
      workflow: "Purchase Approval v2",
      requester: "Rohan Verma",
      department: "CSE Dept",
      priority: "HIGH",
      status: "PENDING",
      sla: "4h remaining",
      step: "Finance Committee Sign-off"
    },
    {
      code: "REQ-2026-0141",
      title: "Annual Tech Fest Auditorium Permission",
      workflow: "College Event Permission",
      requester: "Meera Nair",
      department: "Student Council",
      priority: "MEDIUM",
      status: "IN_PROGRESS",
      sla: "18h remaining",
      step: "Dean Approval"
    },
    {
      code: "REQ-2026-0138",
      title: "Cloud Lab VM Access Provisioning",
      workflow: "IT Support Ticket",
      requester: "Kabir Mehta",
      department: "IT Operations",
      priority: "URGENT",
      status: "OVERDUE",
      sla: "Breached by 2h",
      step: "Infra Lead Escalation"
    },
    {
      code: "REQ-2026-0135",
      title: "Conference Travel Reimbursement",
      workflow: "Expense Reimbursement",
      requester: "Priya Sharma",
      department: "Research Cell",
      priority: "LOW",
      status: "APPROVED",
      sla: "Completed on time",
      step: "Completed"
    },
    {
      code: "REQ-2026-0133",
      title: "Guest Lecture Honorarium Request",
      workflow: "Purchase Approval v2",
      requester: "Arjun Rao",
      department: "ECE Dept",
      priority: "MEDIUM",
      status: "CHANGES_REQUESTED",
      sla: "Paused on requester",
      step: "Awaiting Revised Invoice"
    }
  ];

  let searchQuery = "";
  let statusFilter = "ALL";
  let isLoadingPreview = false;

  window.FlowShell.init({
    activeId: "dashboard",
    pageTitle: "Workspace Dashboard",
    onSearch: (val) => {
      searchQuery = val.trim().toLowerCase();
      const localSearch = document.getElementById("ff-table-search");
      if (localSearch && localSearch.value !== val) {
        localSearch.value = val;
      }
      renderTable();
    }
  });

  function renderTable() {
    const bodyEl = document.getElementById("ff-requests-tbody");
    const emptyEl = document.getElementById("ff-requests-empty");
    const tableWrapEl = document.getElementById("ff-requests-table-wrap");
    if (!bodyEl || !emptyEl || !tableWrapEl) return;

    const { escapeHtml, statusBadge, priorityBadge, renderEmptyState } = window.FlowUI;

    if (isLoadingPreview) {
      emptyEl.classList.add("d-none");
      tableWrapEl.classList.remove("d-none");
      bodyEl.innerHTML = Array.from({ length: 4 })
        .map(
          () => `
        <tr>
          <td><div class="ff-skeleton" style="height: 16px; width: 105px;"></div></td>
          <td><div class="ff-skeleton" style="height: 16px; width: 210px;"></div></td>
          <td><div class="ff-skeleton" style="height: 16px; width: 120px;"></div></td>
          <td><div class="ff-skeleton" style="height: 22px; width: 70px; border-radius: 999px;"></div></td>
          <td><div class="ff-skeleton" style="height: 22px; width: 90px; border-radius: 999px;"></div></td>
          <td><div class="ff-skeleton" style="height: 16px; width: 90px;"></div></td>
          <td><div class="ff-skeleton" style="height: 30px; width: 72px;"></div></td>
        </tr>
      `
        )
        .join("");
      return;
    }

    const filtered = SAMPLE_REQUESTS.filter((item) => {
      const matchesStatus = statusFilter === "ALL" || item.status === statusFilter;
      const hay = `${item.code} ${item.title} ${item.workflow} ${item.requester} ${item.department}`.toLowerCase();
      const matchesQuery = !searchQuery || hay.includes(searchQuery);
      return matchesStatus && matchesQuery;
    });

    if (filtered.length === 0) {
      tableWrapEl.classList.add("d-none");
      emptyEl.classList.remove("d-none");
      emptyEl.innerHTML = renderEmptyState({
        title: "No matching sample requests",
        description: "Try clearing the search query or switching the status filter to inspect sample preview rows.",
        actionHtml: `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm" id="ff-reset-filters-btn">Reset Filters</button>`
      });
      document.getElementById("ff-reset-filters-btn")?.addEventListener("click", () => {
        searchQuery = "";
        statusFilter = "ALL";
        const tableSearch = document.getElementById("ff-table-search");
        const topSearch = document.getElementById("ff-topbar-search-input");
        const selectEl = document.getElementById("ff-status-filter");
        if (tableSearch) tableSearch.value = "";
        if (topSearch) topSearch.value = "";
        if (selectEl) selectEl.value = "ALL";
        renderTable();
      });
      return;
    }

    emptyEl.classList.add("d-none");
    tableWrapEl.classList.remove("d-none");
    bodyEl.innerHTML = filtered
      .map(
        (item) => `
      <tr>
        <td class="fw-semibold text-nowrap">${escapeHtml(item.code)}</td>
        <td>
          <div class="fw-semibold">${escapeHtml(item.title)}</div>
          <div class="text-muted small">${escapeHtml(item.workflow)} • ${escapeHtml(item.department)}</div>
        </td>
        <td class="text-secondary">${escapeHtml(item.requester)}</td>
        <td>${priorityBadge(item.priority)}</td>
        <td>${statusBadge(item.status)}</td>
        <td class="small text-secondary text-nowrap">${escapeHtml(item.sla)}</td>
        <td>
          <button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-inspect-btn" data-code="${escapeHtml(item.code)}">
            Inspect
          </button>
        </td>
      </tr>
    `
      )
      .join("");

    bodyEl.querySelectorAll(".ff-inspect-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        const item = SAMPLE_REQUESTS.find((r) => r.code === btn.dataset.code);
        if (!item) return;
        window.FlowUI.openModal({
          title: `${item.code} — Sample Request Preview`,
          bodyHtml: `
            <div class="mb-3">
              <div class="fw-bold mb-1">${escapeHtml(item.title)}</div>
              <div class="d-flex flex-wrap gap-2">
                ${statusBadge(item.status)}
                ${priorityBadge(item.priority)}
              </div>
            </div>
            <dl class="row small mb-0">
              <dt class="col-4 text-muted">Workflow</dt><dd class="col-8">${escapeHtml(item.workflow)}</dd>
              <dt class="col-4 text-muted">Requester</dt><dd class="col-8">${escapeHtml(item.requester)} (${escapeHtml(item.department)})</dd>
              <dt class="col-4 text-muted">Current Step</dt><dd class="col-8">${escapeHtml(item.step)}</dd>
              <dt class="col-4 text-muted">SLA Status</dt><dd class="col-8">${escapeHtml(item.sla)}</dd>
            </dl>
            <hr>
            <p class="small text-secondary mb-0">Real workflow execution, approvals, and audit trails connect in Phases 6–8.</p>
          `
        });
      });
    });
  }

  document.getElementById("ff-table-search")?.addEventListener("input", (e) => {
    searchQuery = e.target.value.trim().toLowerCase();
    renderTable();
  });

  document.getElementById("ff-status-filter")?.addEventListener("change", (e) => {
    statusFilter = e.target.value;
    renderTable();
  });

  document.getElementById("ff-simulate-loading-btn")?.addEventListener("click", (e) => {
    const btn = e.currentTarget;
    isLoadingPreview = true;
    window.FlowUI.setButtonLoading(btn, true, "Loading...");
    renderTable();
    setTimeout(() => {
      isLoadingPreview = false;
      window.FlowUI.setButtonLoading(btn, false);
      renderTable();
      window.FlowUI.toast("Skeleton loading state preview completed.", "info");
    }, 900);
  });

  document.getElementById("ff-new-request-btn")?.addEventListener("click", () => {
    window.FlowUI.openModal({
      title: "New Request Form (Phase 1 UI Preview)",
      bodyHtml: `
        <form id="ff-modal-request-form">
          <div class="mb-3">
            <label for="ff-req-workflow" class="ff-form-label">Select Workflow</label>
            <select id="ff-req-workflow" class="form-select ff-form-select">
              <option>Purchase Approval v2</option>
              <option>College Event Permission</option>
              <option>IT Support Ticket</option>
              <option>Leave Approval</option>
            </select>
          </div>
          <div class="mb-3">
            <label for="ff-req-title" class="ff-form-label">Request Title</label>
            <input type="text" id="ff-req-title" class="form-control ff-form-control" placeholder="e.g. Lab Projector Replacement" required>
          </div>
          <p class="small text-muted mb-0">Note: Request submission persists to MySQL starting in Phase 7.</p>
        </form>
      `,
      confirmLabel: "Preview Submit",
      onConfirm: (modal) => {
        const titleInput = document.getElementById("ff-req-title");
        if (!titleInput?.value.trim()) {
          window.FlowUI.toast("Please enter a sample request title.", "warning");
          return;
        }
        modal.hide();
        window.FlowUI.toast("Form UI validated. Backend request persistence arrives in Phase 7.", "success");
      }
    });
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
        `Backend unreachable at ${window.FlowConfig?.apiBaseUrl || "localhost:8080"} (${err.message}). Start Spring Boot to verify live API connectivity.`,
        "warning",
        "Backend Offline"
      );
    } finally {
      window.FlowUI.setButtonLoading(btn, false);
    }
  });

  renderTable();
});
