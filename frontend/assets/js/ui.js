/**
 * FlowForge Shared UI Utilities (Phase 1)
 * Reusable toasts, modals, empty states, status badges, button loading, and XSS escaping.
 */
window.FlowUI = (() => {
  const HTML_ESCAPE_MAP = {
    "&": "&amp;",
    "<": "&lt;",
    ">": "&gt;",
    '"': "&quot;",
    "'": "&#39;"
  };

  function escapeHtml(value) {
    if (value === null || value === undefined) return "";
    return String(value).replace(/[&<>"']/g, (ch) => HTML_ESCAPE_MAP[ch]);
  }

  function ensureToastContainer() {
    let container = document.getElementById("ff-toast-container");
    if (!container) {
      container = document.createElement("div");
      container.id = "ff-toast-container";
      container.className = "ff-toast-container";
      container.setAttribute("aria-live", "polite");
      document.body.appendChild(container);
    }
    return container;
  }

  function toast(message, type = "info", title = "") {
    const container = ensureToastContainer();
    const titles = {
      success: "Success",
      warning: "Notice",
      danger: "Action Alert",
      info: "FlowForge UI"
    };

    const toastEl = document.createElement("div");
    toastEl.className = `ff-toast ff-toast--${type}`;
    toastEl.setAttribute("role", "status");
    toastEl.innerHTML = `
      <div>
        <div class="fw-semibold text-dark mb-1">${escapeHtml(title || titles[type] || "Notice")}</div>
        <div class="text-secondary">${escapeHtml(message)}</div>
      </div>
      <button type="button" class="btn-close btn-sm" aria-label="Close"></button>
    `;

    const closeBtn = toastEl.querySelector(".btn-close");
    const removeToast = () => toastEl.remove();
    closeBtn.addEventListener("click", removeToast);
    container.appendChild(toastEl);

    setTimeout(removeToast, 4000);
  }

  function ensureModalElement() {
    let modalEl = document.getElementById("ff-shared-modal");
    if (!modalEl) {
      modalEl = document.createElement("div");
      modalEl.id = "ff-shared-modal";
      modalEl.className = "modal fade";
      modalEl.tabIndex = -1;
      modalEl.setAttribute("aria-hidden", "true");
      modalEl.innerHTML = `
        <div class="modal-dialog modal-dialog-centered">
          <div class="modal-content border-0 shadow">
            <div class="modal-header">
              <h5 class="modal-title fw-bold" id="ff-shared-modal-title">Modal</h5>
              <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
            </div>
            <div class="modal-body" id="ff-shared-modal-body"></div>
            <div class="modal-footer" id="ff-shared-modal-footer">
              <button type="button" class="ff-btn ff-btn-outline" data-bs-dismiss="modal">Close</button>
            </div>
          </div>
        </div>
      `;
      document.body.appendChild(modalEl);
    }
    return modalEl;
  }

  function openModal({ title, bodyHtml, confirmLabel = "", confirmClass = "ff-btn-primary", onConfirm = null }) {
    const modalEl = ensureModalElement();
    document.getElementById("ff-shared-modal-title").textContent = title;
    document.getElementById("ff-shared-modal-body").innerHTML = bodyHtml;

    const footerEl = document.getElementById("ff-shared-modal-footer");
    footerEl.innerHTML = `<button type="button" class="ff-btn ff-btn-outline" data-bs-dismiss="modal">Close</button>`;

    const bsModal = window.bootstrap.Modal.getOrCreateInstance(modalEl);

    if (confirmLabel) {
      const confirmBtn = document.createElement("button");
      confirmBtn.type = "button";
      confirmBtn.className = `ff-btn ${confirmClass}`;
      confirmBtn.textContent = confirmLabel;
      confirmBtn.addEventListener("click", () => {
        if (typeof onConfirm === "function") {
          onConfirm(bsModal);
        } else {
          bsModal.hide();
        }
      });
      footerEl.appendChild(confirmBtn);
    }

    bsModal.show();
    return bsModal;
  }

  function setButtonLoading(button, isLoading, loadingText = "Loading...") {
    if (!button) return;
    if (isLoading) {
      if (!button.dataset.originalHtml) {
        button.dataset.originalHtml = button.innerHTML;
      }
      button.disabled = true;
      button.innerHTML = `<span class="ff-spinner" aria-hidden="true"></span><span>${escapeHtml(loadingText)}</span>`;
    } else if (button.dataset.originalHtml) {
      button.disabled = false;
      button.innerHTML = button.dataset.originalHtml;
    }
  }

  function statusBadge(status) {
    const map = {
      ACTIVE: ["ff-badge-success", "Active"],
      INACTIVE: ["ff-badge-neutral", "Inactive"],
      SUSPENDED: ["ff-badge-danger", "Suspended"],
      ACCEPTED: ["ff-badge-success", "Accepted"],
      EXPIRED: ["ff-badge-neutral", "Expired"],
      REVOKED: ["ff-badge-danger", "Revoked"],
      APPROVED: ["ff-badge-success", "Approved"],
      COMPLETED: ["ff-badge-success", "Completed"],
      IN_PROGRESS: ["ff-badge-blue", "In Progress"],
      PENDING: ["ff-badge-warning", "Pending"],
      CHANGES_REQUESTED: ["ff-badge-warning", "Changes Requested"],
      OVERDUE: ["ff-badge-danger", "Overdue"],
      WARNING: ["ff-badge-warning", "Warning"],
      PAUSED: ["ff-badge-neutral", "Paused"],
      REJECTED: ["ff-badge-danger", "Rejected"],
      DRAFT: ["ff-badge-neutral", "Draft"],
      PUBLISHED: ["ff-badge-success", "Published"],
      ARCHIVED: ["ff-badge-neutral", "Archived"],
      RUNNING: ["ff-badge-blue", "Running"],
      SUBMITTED: ["ff-badge-blue", "Submitted"],
      WAITING_FOR_APPROVAL: ["ff-badge-warning", "Waiting for Approval"],
      INFORMATION_REQUESTED: ["ff-badge-warning", "Info Requested"],
      SENT_BACK: ["ff-badge-warning", "Sent Back"],
      DELEGATED: ["ff-badge-blue", "Delegated"],
      SATISFIED: ["ff-badge-success", "Satisfied"],
      CANCELLED: ["ff-badge-neutral", "Cancelled"],
      FAILED: ["ff-badge-danger", "Failed"]
    };
    const [cls, label] = map[status] || ["ff-badge-neutral", status || "Unknown"];
    return `<span class="ff-badge ${cls}">${escapeHtml(label)}</span>`;
  }

  function formatDate(isoString) {
    if (!isoString) return "—";
    const date = new Date(isoString);
    if (Number.isNaN(date.getTime())) return "—";
    return date.toLocaleString(undefined, {
      year: "numeric",
      month: "short",
      day: "numeric",
      hour: "2-digit",
      minute: "2-digit"
    });
  }

  function confirmAction({
    title,
    message,
    confirmLabel = "Confirm",
    confirmClass = "ff-btn-danger",
    onConfirm
  }) {
    return openModal({
      title,
      bodyHtml: `<p class="text-secondary small mb-0">${escapeHtml(message)}</p>`,
      confirmLabel,
      confirmClass,
      onConfirm
    });
  }

  function renderPagination(containerEl, pageData, onPageChange) {
    if (!containerEl) return;
    if (!pageData || pageData.totalElements === 0) {
      containerEl.innerHTML = "";
      return;
    }

    const currentPage = pageData.page || 0;
    const totalPages = Math.max(1, pageData.totalPages || 1);
    const startItem = currentPage * pageData.size + 1;
    const endItem = Math.min(pageData.totalElements, startItem + (pageData.items?.length || 0) - 1);

    containerEl.innerHTML = `
      <div class="d-flex flex-wrap align-items-center justify-content-between gap-2 pt-3 border-top">
        <div class="small text-secondary">
          Showing <strong>${startItem}–${endItem}</strong> of <strong>${pageData.totalElements}</strong>
        </div>
        <div class="d-flex align-items-center gap-2">
          <button type="button" class="ff-btn ff-btn-outline ff-btn-sm" data-ff-page="${currentPage - 1}" ${pageData.first ? "disabled" : ""}>
            Previous
          </button>
          <span class="small text-muted">Page ${currentPage + 1} of ${totalPages}</span>
          <button type="button" class="ff-btn ff-btn-outline ff-btn-sm" data-ff-page="${currentPage + 1}" ${pageData.last ? "disabled" : ""}>
            Next
          </button>
        </div>
      </div>
    `;

    containerEl.querySelectorAll("[data-ff-page]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const nextPage = Number(btn.getAttribute("data-ff-page"));
        if (!Number.isNaN(nextPage) && nextPage >= 0 && nextPage < totalPages) {
          onPageChange(nextPage);
        }
      });
    });
  }

  function priorityBadge(priority) {
    const map = {
      URGENT: ["ff-badge-danger", "Urgent"],
      HIGH: ["ff-badge-warning", "High"],
      NORMAL: ["ff-badge-blue", "Normal"],
      MEDIUM: ["ff-badge-blue", "Medium"],
      LOW: ["ff-badge-neutral", "Low"]
    };
    const [cls, label] = map[priority] || ["ff-badge-neutral", priority || "Normal"];
    return `<span class="ff-badge ${cls}">${escapeHtml(label)}</span>`;
  }

  function renderEmptyState({ title, description, actionHtml = "" }) {
    return `
      <div class="ff-empty-state">
        <div class="ff-empty-icon" aria-hidden="true">
          <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <rect x="3" y="4" width="18" height="16" rx="2"></rect>
            <path d="M3 10h18"></path>
            <path d="M9 15h6"></path>
          </svg>
        </div>
        <h6 class="fw-bold mb-1">${escapeHtml(title)}</h6>
        <p class="text-secondary small mb-3 mx-auto" style="max-width: 420px;">${escapeHtml(description)}</p>
        ${actionHtml}
      </div>
    `;
  }

  return {
    escapeHtml,
    toast,
    openModal,
    setButtonLoading,
    statusBadge,
    priorityBadge,
    renderEmptyState,
    formatDate,
    confirmAction,
    renderPagination
  };
})();
