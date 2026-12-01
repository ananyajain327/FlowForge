(() => {
  const FIELDS = [
    "inAppEnabled",
    "emailEnabled",
    "taskAssignmentEnabled",
    "approvalEnabled",
    "requestStatusEnabled",
    "slaWarningEnabled",
    "escalationEnabled",
    "workflowUpdateEnabled"
  ];

  document.addEventListener("DOMContentLoaded", () => {
    window.FlowShell.init({
      activeId: "notification-settings",
      pageTitle: "Notification Settings"
    });

    loadPreferences();
    loadEmailAdminPanel();

    document.getElementById("ff-np-form")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      const payload = {};
      FIELDS.forEach((f) => {
        const el = document.getElementById(`pref-${f}`);
        if (el) payload[f] = el.checked;
      });
      try {
        await window.FlowApi.updateNotificationPreferences(payload);
        window.FlowUI.toast("Notification preferences saved.", "success");
      } catch (err) {
        window.FlowUI.toast(err.message || "Failed to save preferences.", "danger");
      }
    });
  });

  async function loadPreferences() {
    const alertEl = document.getElementById("ff-np-alert");
    try {
      const res = await window.FlowApi.getNotificationPreferences();
      const prefs = res?.data || {};
      FIELDS.forEach((f) => {
        const el = document.getElementById(`pref-${f}`);
        if (el) el.checked = prefs[f] !== false;
      });
    } catch (err) {
      if (alertEl) {
        alertEl.textContent = err.message || "Failed to load notification preferences.";
        alertEl.classList.remove("d-none");
      }
    }
  }

  async function loadEmailAdminPanel() {
    const user = window.FlowAuth?.getUser();
    const isAdmin = (user?.roles || []).includes("ADMIN");
    const panel = document.getElementById("ff-email-admin-panel");
    if (!isAdmin || !panel) return;

    panel.classList.remove("d-none");
    try {
      const [statusRes, failedRes] = await Promise.all([
        window.FlowApi.getEmailDeliveryStatus(),
        window.FlowApi.getFailedEmailJobs({ page: 0, size: 10 })
      ]);
      const summary = statusRes?.data || {};
      const badge = document.getElementById("ff-email-mode-badge");
      if (badge) {
        badge.textContent = summary.mailEnabled ? "SMTP Enabled" : "SMTP Disabled (Dev Mode)";
        badge.className = `badge ${summary.mailEnabled ? "bg-success" : "bg-secondary"}`;
      }
      document.getElementById("ff-email-pending").textContent = String(summary.pendingCount ?? 0);
      document.getElementById("ff-email-retrying").textContent = String(summary.retryingCount ?? 0);
      document.getElementById("ff-email-sent").textContent = String(summary.sentCount ?? 0);
      document.getElementById("ff-email-failed").textContent = String(summary.failedCount ?? 0);

      const failedJobs = failedRes?.data?.content || [];
      const listEl = document.getElementById("ff-email-failed-list");
      if (!listEl) return;
      if (failedJobs.length === 0) {
        listEl.innerHTML = `<div class="small text-muted">No failed email delivery jobs.</div>`;
        return;
      }
      const { escapeHtml } = window.FlowUI;
      listEl.innerHTML = `
        <div class="table-responsive">
          <table class="table table-sm align-middle mb-0">
            <thead><tr><th>Recipient</th><th>Subject</th><th>Retries</th><th>Error</th><th></th></tr></thead>
            <tbody>
              ${failedJobs.map((j) => `
                <tr>
                  <td class="small">${escapeHtml(j.recipientEmail)}</td>
                  <td class="small">${escapeHtml(j.subject)}</td>
                  <td class="small">${j.retryCount}/${j.maxRetries}</td>
                  <td class="small text-danger">${escapeHtml(j.lastError || "")}</td>
                  <td class="text-end"><button type="button" class="btn btn-sm btn-outline-primary" data-retry-id="${escapeHtml(j.id)}">Retry</button></td>
                </tr>
              `).join("")}
            </tbody>
          </table>
        </div>
      `;
      listEl.querySelectorAll("button[data-retry-id]").forEach((btn) => {
        btn.addEventListener("click", async () => {
          try {
            await window.FlowApi.retryEmailJob(btn.dataset.retryId);
            window.FlowUI.toast("Email job queued for retry.", "success");
            loadEmailAdminPanel();
          } catch (err) {
            window.FlowUI.toast(err.message || "Retry failed.", "danger");
          }
        });
      });
    } catch {
      // Ignore if endpoint unavailable
    }
  }
})();
