/**
 * FlowForge My Requests / Workflow Instances Directory (Phase 6)
 */
document.addEventListener("DOMContentLoaded", () => {
  const state = {
    status: "",
    scope: "mine",
    page: 0,
    size: 10
  };

  window.FlowShell.init({
    activeId: "requests",
    pageTitle: "My Requests"
  });

  const { escapeHtml, statusBadge, renderEmptyState, renderPagination, formatDate } = window.FlowUI;
  const user = window.FlowAuth?.getUser() || null;
  const roles = user?.roles || [];
  const canViewAllOrg = roles.includes("ADMIN") || roles.includes("MANAGER");

  if (canViewAllOrg) {
    document.getElementById("ff-req-scope-org")?.classList.remove("d-none");
  }

  function showAlert(message) {
    const el = document.getElementById("ff-req-alert");
    if (!el) return;
    if (!message) {
      el.classList.add("d-none");
      el.textContent = "";
      return;
    }
    el.textContent = message;
    el.classList.remove("d-none");
  }

  function renderLoading() {
    const tbody = document.getElementById("ff-req-tbody");
    const emptyEl = document.getElementById("ff-req-empty");
    const wrapEl = document.getElementById("ff-req-table-wrap");
    if (!tbody) return;
    emptyEl?.classList.add("d-none");
    wrapEl?.classList.remove("d-none");
    tbody.innerHTML = Array.from({ length: 4 })
      .map(
        () => `
      <tr>
        <td><div class="ff-skeleton" style="height: 16px; width: 170px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 45px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 130px;"></div></td>
        <td><div class="ff-skeleton" style="height: 22px; width: 110px; border-radius: 999px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 110px;"></div></td>
        <td><div class="ff-skeleton" style="height: 28px; width: 90px;"></div></td>
      </tr>
    `
      )
      .join("");
  }

  function renderInstances(pageData) {
    const tbody = document.getElementById("ff-req-tbody");
    const emptyEl = document.getElementById("ff-req-empty");
    const wrapEl = document.getElementById("ff-req-table-wrap");
    const pagEl = document.getElementById("ff-req-pagination");
    if (!tbody || !emptyEl || !wrapEl) return;

    const items = pageData?.items || [];
    if (items.length === 0) {
      wrapEl.classList.add("d-none");
      emptyEl.classList.remove("d-none");
      emptyEl.innerHTML = renderEmptyState({
        title: "No workflow instances found",
        description: state.status
          ? "No requests match the selected status filter."
          : "You haven't started any workflow requests yet.",
        actionHtml: `<a href="workflows.html" class="ff-btn ff-btn-primary ff-btn-sm">Browse Published Workflows</a>`
      });
      if (pagEl) pagEl.innerHTML = "";
      return;
    }

    emptyEl.classList.add("d-none");
    wrapEl.classList.remove("d-none");

    tbody.innerHTML = items
      .map((inst) => {
        const canCancel = inst.status === "RUNNING" || inst.status === "WAITING_FOR_APPROVAL";
        return `
        <tr>
          <td>
            <div class="fw-semibold">${escapeHtml(inst.workflowName)}</div>
            <div class="text-muted small">${escapeHtml(inst.workflowCode)} • by ${escapeHtml(inst.initiatedByName)}</div>
          </td>
          <td class="small">v${escapeHtml(inst.versionNumber)}</td>
          <td class="small text-secondary">${escapeHtml(inst.currentStepName || "—")}</td>
          <td>${statusBadge(inst.status)}</td>
          <td class="small text-secondary text-nowrap">${escapeHtml(formatDate(inst.startedAt))}</td>
          <td>
            <div class="d-flex flex-wrap gap-1">
              <a href="request-detail.html?id=${encodeURIComponent(inst.id)}" class="ff-btn ff-btn-outline ff-btn-sm">Inspect</a>
              ${
                canCancel
                  ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm text-danger ff-req-cancel" data-id="${escapeHtml(inst.id)}" data-name="${escapeHtml(inst.workflowName)}">Cancel</button>`
                  : ""
              }
            </div>
          </td>
        </tr>
      `;
      })
      .join("");

    tbody.querySelectorAll(".ff-req-cancel").forEach((btn) => {
      btn.addEventListener("click", () => {
        window.FlowUI.confirmAction({
          title: "Cancel Workflow Request",
          message: `Cancel "${btn.dataset.name}"? This stops execution immediately and cannot be undone.`,
          confirmLabel: "Cancel Request",
          confirmClass: "ff-btn-danger",
          onConfirm: async (modal) => {
            try {
              await window.FlowApi.cancelWorkflowInstance(btn.dataset.id, "Cancelled by user");
              modal.hide();
              window.FlowUI.toast("Workflow instance cancelled.", "success");
              await loadInstances();
            } catch (err) {
              window.FlowUI.toast(err.message || "Could not cancel workflow instance.", "danger");
            }
          }
        });
      });
    });

    if (pagEl) {
      renderPagination(pagEl, pageData, (newPage) => {
        state.page = newPage;
        loadInstances();
      });
    }
  }

  async function loadInstances() {
    showAlert("");
    renderLoading();
    try {
      const params = {
        page: state.page,
        size: state.size,
        sortBy: "startedAt",
        sortDir: "desc"
      };
      if (state.status) params.status = state.status;
      if (state.scope === "mine" && user?.id) {
        params.initiatedBy = user.id;
      }
      const res = await window.FlowApi.listWorkflowInstances(params);
      renderInstances(res.data);
    } catch (err) {
      showAlert(err.message || "Failed to load workflow instances.");
    }
  }

  document.getElementById("ff-req-status")?.addEventListener("change", (e) => {
    state.status = e.target.value;
    state.page = 0;
    loadInstances();
  });

  document.getElementById("ff-req-scope")?.addEventListener("change", (e) => {
    state.scope = e.target.value;
    state.page = 0;
    loadInstances();
  });

  loadInstances();
});
