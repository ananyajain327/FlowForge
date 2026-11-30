/**
 * FlowForge Task Inbox Page (Phase 7)
 */
document.addEventListener("DOMContentLoaded", () => {
  const state = {
    mode: "",
    status: "",
    priority: "",
    search: "",
    page: 0,
    size: 10
  };

  let searchDebounce = null;

  window.FlowShell.init({
    activeId: "tasks",
    pageTitle: "Task Inbox",
    onSearch: (val) => {
      const input = document.getElementById("ff-task-search");
      if (input) input.value = val;
      scheduleSearch(val);
    }
  });

  const { escapeHtml, statusBadge, priorityBadge, renderEmptyState, renderPagination, formatDate } = window.FlowUI;
  const user = window.FlowAuth?.getUser() || null;
  const roles = user?.roles || [];
  const isPrivileged = roles.includes("ADMIN") || roles.includes("MANAGER");

  if (isPrivileged) {
    document.getElementById("ff-task-mode-org")?.classList.remove("d-none");
  }

  function showAlert(message) {
    const el = document.getElementById("ff-task-alert");
    if (!el) return;
    if (!message) {
      el.classList.add("d-none");
      el.textContent = "";
      return;
    }
    el.textContent = message;
    el.classList.remove("d-none");
  }

  function scheduleSearch(val) {
    clearTimeout(searchDebounce);
    searchDebounce = setTimeout(() => {
      state.search = val.trim();
      state.page = 0;
      loadTasks();
    }, 250);
  }

  async function loadStats() {
    try {
      const res = await window.FlowApi.getTaskStats();
      const s = res.data;
      document.getElementById("ff-task-kpi-pending").textContent = s.myAssignedPending;
      document.getElementById("ff-task-kpi-inprogress").textContent = `${s.myInProgress} in progress`;
      document.getElementById("ff-task-kpi-unassigned").textContent = s.eligibleUnassigned;
      document.getElementById("ff-task-kpi-high").textContent = s.highPriorityOpen;
      document.getElementById("ff-task-kpi-overdue").textContent = s.overdueOpen;
      document.getElementById("ff-task-kpi-completed").textContent = `${s.completedByMe} completed by me`;
    } catch {
      // Non-blocking
    }
  }

  function renderLoading() {
    const tbody = document.getElementById("ff-task-tbody");
    const emptyEl = document.getElementById("ff-task-empty");
    const wrapEl = document.getElementById("ff-task-table-wrap");
    if (!tbody) return;
    emptyEl?.classList.add("d-none");
    wrapEl?.classList.remove("d-none");
    tbody.innerHTML = Array.from({ length: 4 })
      .map(
        () => `
      <tr>
        <td><div class="ff-skeleton" style="height: 16px; width: 105px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 200px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 110px;"></div></td>
        <td><div class="ff-skeleton" style="height: 22px; width: 70px; border-radius: 999px;"></div></td>
        <td><div class="ff-skeleton" style="height: 22px; width: 85px; border-radius: 999px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 105px;"></div></td>
        <td><div class="ff-skeleton" style="height: 28px; width: 110px;"></div></td>
      </tr>
    `
      )
      .join("");
  }

  function renderTasks(pageData) {
    const tbody = document.getElementById("ff-task-tbody");
    const emptyEl = document.getElementById("ff-task-empty");
    const wrapEl = document.getElementById("ff-task-table-wrap");
    const pagEl = document.getElementById("ff-task-pagination");
    if (!tbody || !emptyEl || !wrapEl) return;

    const items = pageData?.items || [];
    if (items.length === 0) {
      wrapEl.classList.add("d-none");
      emptyEl.classList.remove("d-none");
      emptyEl.innerHTML = renderEmptyState({
        title: "No tasks in this view",
        description: state.status || state.priority || state.search || state.mode
          ? "No tasks match your active inbox filters."
          : "You have no pending or eligible tasks right now."
      });
      if (pagEl) pagEl.innerHTML = "";
      return;
    }

    emptyEl.classList.add("d-none");
    wrapEl.classList.remove("d-none");

    tbody.innerHTML = items
      .map((t) => {
        const assigneeText = t.assignedUserName
          ? escapeHtml(t.assignedUserName)
          : t.assignedRoleName
            ? `<span class="text-primary fw-semibold">Unassigned (${escapeHtml(t.assignedRoleName)})</span>`
            : "Unassigned";
        const canClaim = !t.assignedUserId && (t.status === "PENDING" || t.status === "IN_PROGRESS");

        return `
        <tr>
          <td class="fw-semibold text-nowrap"><code>${escapeHtml(t.taskNumber)}</code></td>
          <td>
            <div class="fw-semibold">${escapeHtml(t.title)}</div>
            <div class="text-muted small">
              ${t.requestNumber ? `<code>${escapeHtml(t.requestNumber)}</code> • ` : ""}${escapeHtml(t.workflowName)}
            </div>
          </td>
          <td class="small">${assigneeText}</td>
          <td>${priorityBadge(t.priority)}</td>
          <td>
            ${statusBadge(t.status)}
            ${t.overdue ? `<span class="ff-badge ff-badge-danger ms-1">Overdue</span>` : ""}
          </td>
          <td class="small text-secondary text-nowrap">${t.dueAt ? escapeHtml(formatDate(t.dueAt)) : "No deadline"}</td>
          <td>
            <div class="d-flex flex-wrap gap-1">
              <a href="task-detail.html?id=${encodeURIComponent(t.id)}" class="ff-btn ff-btn-outline ff-btn-sm">Inspect</a>
              ${
                canClaim
                  ? `<button type="button" class="ff-btn ff-btn-primary ff-btn-sm ff-task-claim" data-id="${escapeHtml(t.id)}" data-num="${escapeHtml(t.taskNumber)}">Claim</button>`
                  : ""
              }
            </div>
          </td>
        </tr>
      `;
      })
      .join("");

    tbody.querySelectorAll(".ff-task-claim").forEach((btn) => {
      btn.addEventListener("click", async () => {
        try {
          await window.FlowApi.assignTask(btn.dataset.id, { action: "CLAIM" });
          window.FlowUI.toast(`Claimed ${btn.dataset.num}.`, "success");
          await Promise.all([loadStats(), loadTasks()]);
        } catch (err) {
          window.FlowUI.toast(err.message || "Could not claim task.", "danger");
        }
      });
    });

    if (pagEl) {
      renderPagination(pagEl, pageData, (newPage) => {
        state.page = newPage;
        loadTasks();
      });
    }
  }

  async function loadTasks() {
    showAlert("");
    renderLoading();
    try {
      const params = {
        page: state.page,
        size: state.size,
        sortBy: "createdAt",
        sortDir: "desc"
      };
      if (state.status) params.status = state.status;
      if (state.priority) params.priority = state.priority;
      if (state.search) params.search = state.search;

      let res;
      if (state.mode === "ALL_ORG") {
        res = await window.FlowApi.listTasks(params);
      } else {
        if (state.mode) params.mode = state.mode;
        res = await window.FlowApi.getMyTaskInbox(params);
      }
      renderTasks(res.data);
    } catch (err) {
      showAlert(err.message || "Failed to load tasks.");
    }
  }

  document.getElementById("ff-task-mode")?.addEventListener("change", (e) => {
    state.mode = e.target.value;
    state.page = 0;
    loadTasks();
  });

  document.getElementById("ff-task-status")?.addEventListener("change", (e) => {
    state.status = e.target.value;
    state.page = 0;
    loadTasks();
  });

  document.getElementById("ff-task-priority")?.addEventListener("change", (e) => {
    state.priority = e.target.value;
    state.page = 0;
    loadTasks();
  });

  document.getElementById("ff-task-search")?.addEventListener("input", (e) => {
    scheduleSearch(e.target.value);
  });

  document.getElementById("ff-task-refresh-btn")?.addEventListener("click", () => {
    loadStats();
    loadTasks();
  });

  loadStats();
  loadTasks();
});
