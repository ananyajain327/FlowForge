/**
 * FlowForge UI Design System & Reusable Components Showcase (Phase 1)
 */
document.addEventListener("DOMContentLoaded", () => {
  window.FlowShell.init({
    activeId: "components",
    pageTitle: "UI Design System & Components",
    requireAuth: false
  });

  document.querySelectorAll("[data-toast-type]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const type = btn.getAttribute("data-toast-type");
      window.FlowUI.toast(`This is a reusable ${type} toast notification.`, type);
    });
  });

  document.getElementById("ff-demo-info-modal")?.addEventListener("click", () => {
    window.FlowUI.openModal({
      title: "Reusable Information Modal",
      bodyHtml: `<p class="mb-0 text-secondary">Modals share consistent spacing, typography, and accessible close controls across FlowForge.</p>`
    });
  });

  document.getElementById("ff-demo-confirm-modal")?.addEventListener("click", () => {
    window.FlowUI.openModal({
      title: "Confirm Sample Action",
      bodyHtml: `<p class="mb-0 text-secondary">Are you sure you want to trigger this UI confirmation example?</p>`,
      confirmLabel: "Confirm Action",
      confirmClass: "ff-btn-danger",
      onConfirm: (modal) => {
        modal.hide();
        window.FlowUI.toast("Confirmation callback executed.", "success");
      }
    });
  });

  document.getElementById("ff-demo-loading-btn")?.addEventListener("click", (e) => {
    const btn = e.currentTarget;
    window.FlowUI.setButtonLoading(btn, true, "Processing...");
    setTimeout(() => {
      window.FlowUI.setButtonLoading(btn, false);
      window.FlowUI.toast("Button returned to idle state.", "info");
    }, 1000);
  });

  const emptyDemoHost = document.getElementById("ff-demo-empty-host");
  if (emptyDemoHost) {
    emptyDemoHost.innerHTML = window.FlowUI.renderEmptyState({
      title: "No Pending Approvals Found",
      description: "Reusable empty states guide users clearly when lists, search results, or inboxes contain zero items.",
      actionHtml: `<a href="dashboard.html" class="ff-btn ff-btn-primary ff-btn-sm">Back to Dashboard</a>`
    });
  }

  const demoForm = document.getElementById("ff-demo-form");
  if (demoForm) {
    demoForm.addEventListener("submit", (e) => {
      e.preventDefault();
      demoForm.classList.add("was-validated");
      if (demoForm.checkValidity()) {
        window.FlowUI.toast("Reusable form validation passed!", "success");
      } else {
        window.FlowUI.toast("Please complete the required fields.", "warning");
      }
    });
  }
});
