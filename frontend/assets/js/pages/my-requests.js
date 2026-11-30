/**
 * FlowForge My Requests Directory Page (Phase 7)
 */
document.addEventListener("DOMContentLoaded", () => {
  const state = {
    status: "",
    search: "",
    scope: "mine",
    page: 0,
    size: 10
  };

  let searchDebounce = null;

  window.FlowShell.init({
    activeId: "requests",
    pageTitle: "My Requests",
    onSearch: (val) => {
      const input = document.getElementById("ff-req-search");
      if (input) input.value = val;
      scheduleSearch(val);
    }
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

  function scheduleSearch(val) {
    clearTimeout(searchDebounce);
    searchDebounce = setTimeout(() => {
      state.search = val.trim();
      state.page = 0;
      loadRequests();
    }, 250);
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
        <td><div class="ff-skeleton" style="height: 16px; width: 110px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 190px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 120px;"></div></td>
        <td><div class="ff-skeleton" style="height: 22px; width: 100px; border-radius: 999px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 110px;"></div></td>
        <td><div class="ff-skeleton" style="height: 28px; width: 120px;"></div></td>
      </tr>
    `
      )
      .join("");
  }

  function renderRequests(pageData) {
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
        title: "No requests found",
        description: state.status || state.search
          ? "No requests match your active filters."
          : "You haven't created any workflow requests yet.",
        actionHtml: `<a href="workflows.html" class="ff-btn ff-btn-primary ff-btn-sm">Start a Workflow Request</a>`
      });
      if (pagEl) pagEl.innerHTML = "";
      return;
    }

    emptyEl.classList.add("d-none");
    wrapEl.classList.remove("d-none");

    tbody.innerHTML = items
      .map((req) => {
        const isDraft = req.status === "DRAFT";
        const canCancel =
          req.status === "DRAFT" ||
          req.status === "SUBMITTED" ||
          req.status === "IN_PROGRESS" ||
          req.status === "WAITING_FOR_APPROVAL";
        const dateVal = req.submittedAt || req.updatedAt;

        return `
        <tr>
          <td class="fw-semibold text-nowrap">
            <code>${escapeHtml(req.requestNumber)}</code>
          </td>
          <td>
            <div class="fw-semibold">${escapeHtml(req.title)}</div>
            <div class="text-muted small">${escapeHtml(req.workflowName)} • ${escapeHtml(req.requesterName)}</div>
          </td>
          <td class="small text-secondary">${escapeHtml(req.currentStepName || (isDraft ? "Not submitted" : "—"))}</td>
          <td>${statusBadge(req.status)}</td>
          <td class="small text-secondary text-nowrap">${escapeHtml(formatDate(dateVal))}</td>
          <td>
            <div class="d-flex flex-wrap gap-1">
              <a href="request-detail.html?requestId=${encodeURIComponent(req.id)}" class="ff-btn ff-btn-outline ff-btn-sm">Inspect</a>
              ${
                isDraft
                  ? `<button type="button" class="ff-btn ff-btn-primary ff-btn-sm ff-req-submit" data-id="${escapeHtml(req.id)}" data-num="${escapeHtml(req.requestNumber)}">Submit</button>
                     <button type="button" class="ff-btn ff-btn-outline ff-btn-sm text-danger ff-req-delete" data-id="${escapeHtml(req.id)}" data-num="${escapeHtml(req.requestNumber)}">Delete</button>`
                  : canCancel
                    ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm text-danger ff-req-cancel" data-id="${escapeHtml(req.id)}" data-num="${escapeHtml(req.requestNumber)}">Cancel</button>`
                    : ""
              }
            </div>
          </td>
        </tr>
      `;
      })
      .join("");

    tbody.querySelectorAll(".ff-req-submit").forEach((btn) => {
      btn.addEventListener("click", () => {
        window.FlowUI.confirmAction({
          title: "Submit Draft Request",
          message: `Submit ${btn.dataset.num} to start workflow execution?`,
          confirmLabel: "Submit Request",
          confirmClass: "ff-btn-primary",
          onConfirm: async (modal) => {
            try {
              await window.FlowApi.submitRequestDraft(btn.dataset.id);
              modal.hide();
              window.FlowUI.toast("Request submitted.", "success");
              await loadRequests();
            } catch (err) {
              window.FlowUI.toast(err.message || "Could not submit draft.", "danger");
            }
          }
        });
      });
    });

    tbody.querySelectorAll(".ff-req-delete").forEach((btn) => {
      btn.addEventListener("click", () => {
        window.FlowUI.confirmAction({
          title: "Delete Draft",
          message: `Delete draft ${btn.dataset.num}? This cannot be undone.`,
          confirmLabel: "Delete Draft",
          confirmClass: "ff-btn-danger",
          onConfirm: async (modal) => {
            try {
              await window.FlowApi.deleteRequestDraft(btn.dataset.id);
              modal.hide();
              window.FlowUI.toast("Draft deleted.", "success");
              await loadRequests();
            } catch (err) {
              window.FlowUI.toast(err.message || "Could not delete draft.", "danger");
            }
          }
        });
      });
    });

    tbody.querySelectorAll(".ff-req-cancel").forEach((btn) => {
      btn.addEventListener("click", () => {
        window.FlowUI.confirmAction({
          title: "Cancel Request",
          message: `Cancel ${btn.dataset.num}? Active workflow execution and open tasks will be cancelled.`,
          confirmLabel: "Cancel Request",
          confirmClass: "ff-btn-danger",
          onConfirm: async (modal) => {
            try {
              await window.FlowApi.cancelRequest(btn.dataset.id, "Cancelled by user");
              modal.hide();
              window.FlowUI.toast("Request cancelled.", "success");
              await loadRequests();
            } catch (err) {
              window.FlowUI.toast(err.message || "Could not cancel request.", "danger");
            }
          }
        });
      });
    });

    if (pagEl) {
      renderPagination(pagEl, pageData, (newPage) => {
        state.page = newPage;
        loadRequests();
      });
    }
  }

  async function loadRequests() {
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
      if (state.search) params.search = state.search;
      if (state.scope === "mine" && user?.id) {
        params.requesterId = user.id;
      }
      const res = await window.FlowApi.listRequests(params);
      renderRequests(res.data);
    } catch (err) {
      showAlert(err.message || "Failed to load requests.");
    }
  }

  document.getElementById("ff-req-search")?.addEventListener("input", (e) => {
    scheduleSearch(e.target.value);
  });

  document.getElementById("ff-req-status")?.addEventListener("change", (e) => {
    state.status = e.target.value;
    state.page = 0;
    loadRequests();
  });

  document.getElementById("ff-req-scope")?.addEventListener("change", (e) => {
    state.scope = e.target.value;
    state.page = 0;
    loadRequests();
  });

  loadRequests();
});
