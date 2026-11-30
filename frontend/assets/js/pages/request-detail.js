/**
 * FlowForge Workflow Instance Detail & Execution Timeline Page (Phase 6)
 */
document.addEventListener("DOMContentLoaded", () => {
  window.FlowShell.init({
    activeId: "requests",
    pageTitle: "Request Details"
  });

  const { escapeHtml, statusBadge, formatDate } = window.FlowUI;
  const params = new URLSearchParams(window.location.search);
  const instanceId = params.get("id");

  function showAlert(message) {
    const el = document.getElementById("ff-inst-alert");
    if (!el) return;
    if (!message) {
      el.classList.add("d-none");
      el.textContent = "";
      return;
    }
    el.textContent = message;
    el.classList.remove("d-none");
  }

  function eventBadgeClass(eventType) {
    switch (eventType) {
      case "WORKFLOW_COMPLETED":
        return "ff-timeline-dot--success";
      case "WORKFLOW_FAILED":
      case "WORKFLOW_CANCELLED":
        return "ff-timeline-dot--danger";
      case "APPROVAL_REQUIRED":
        return "ff-timeline-dot--warning";
      default:
        return "ff-timeline-dot--info";
    }
  }

  function renderTimeline(events) {
    const host = document.getElementById("ff-inst-timeline");
    const countEl = document.getElementById("ff-inst-event-count");
    if (!host) return;

    const list = events || [];
    if (countEl) countEl.textContent = `${list.length} event${list.length === 1 ? "" : "s"}`;

    if (list.length === 0) {
      host.innerHTML = `<div class="small text-muted">No execution events recorded yet.</div>`;
      return;
    }

    host.innerHTML = list
      .map(
        (ev) => `
      <div class="ff-timeline-item">
        <div class="ff-timeline-dot ${eventBadgeClass(ev.eventType)}"></div>
        <div class="ff-timeline-content">
          <div class="d-flex flex-wrap justify-content-between align-items-center gap-2">
            <span class="fw-semibold small">${escapeHtml(ev.eventType.replace(/_/g, " "))}</span>
            <span class="text-muted" style="font-size: 0.75rem;">${escapeHtml(formatDate(ev.occurredAt))}</span>
          </div>
          <div class="small text-secondary mt-1">${escapeHtml(ev.description || "—")}</div>
          ${
            ev.stepName
              ? `<div class="text-muted mt-1" style="font-size: 0.75rem;">Step: <code>${escapeHtml(ev.stepKey)}</code> (${escapeHtml(ev.stepName)})</div>`
              : ""
          }
        </div>
      </div>
    `
      )
      .join("");
  }

  function renderFormData(formData) {
    const host = document.getElementById("ff-inst-form-data");
    if (!host) return;

    const entries = Object.entries(formData || {});
    if (entries.length === 0) {
      host.innerHTML = `<div class="small text-muted">No form data submitted with this request.</div>`;
      return;
    }

    host.innerHTML = `
      <dl class="row mb-0 small">
        ${entries
          .map(
            ([key, val]) => `
          <dt class="col-sm-5 text-secondary text-break mb-2">${escapeHtml(key)}</dt>
          <dd class="col-sm-7 fw-medium text-break mb-2">${val === null || val === undefined || val === "" ? '<span class="text-muted">—</span>' : escapeHtml(String(val))}</dd>
        `
          )
          .join("")}
      </dl>
    `;
  }

  async function loadInstance() {
    if (!instanceId) {
      showAlert("No workflow instance ID specified in the URL.");
      return;
    }

    showAlert("");
    try {
      const [instRes, histRes, stepRes] = await Promise.all([
        window.FlowApi.getWorkflowInstance(instanceId),
        window.FlowApi.getWorkflowInstanceHistory(instanceId),
        window.FlowApi.getWorkflowInstanceCurrentStep(instanceId)
      ]);

      const inst = instRes.data;
      const step = stepRes.data;

      document.getElementById("ff-inst-title").textContent = inst.workflowName;
      document.getElementById("ff-inst-subtitle").textContent = `${inst.workflowCode} • Instance ${inst.id}`;
      document.getElementById("ff-inst-status-badge").innerHTML = statusBadge(inst.status);
      document.getElementById("ff-inst-version").textContent = `v${inst.versionNumber}`;
      document.getElementById("ff-inst-current-step").textContent = inst.currentStepName || "—";
      document.getElementById("ff-inst-step-type").textContent = step?.stepType ? `Type: ${step.stepType}` : "No active step";
      document.getElementById("ff-inst-initiator").textContent = inst.initiatedByName;
      document.getElementById("ff-inst-started").textContent = `Started ${formatDate(inst.startedAt)}`;
      document.getElementById("ff-inst-completed").textContent = inst.completedAt ? formatDate(inst.completedAt) : "In progress";
      document.getElementById("ff-inst-updated").textContent = `Updated ${formatDate(inst.updatedAt)}`;

      const cancelBtn = document.getElementById("ff-inst-cancel-btn");
      if (cancelBtn) {
        const canCancel = inst.status === "RUNNING" || inst.status === "WAITING_FOR_APPROVAL";
        cancelBtn.classList.toggle("d-none", !canCancel);
        cancelBtn.onclick = () => {
          window.FlowUI.confirmAction({
            title: "Cancel Workflow Request",
            message: `Cancel "${inst.workflowName}"? This stops execution immediately.`,
            confirmLabel: "Cancel Request",
            confirmClass: "ff-btn-danger",
            onConfirm: async (modal) => {
              try {
                await window.FlowApi.cancelWorkflowInstance(inst.id, "Cancelled from instance detail page");
                modal.hide();
                window.FlowUI.toast("Workflow instance cancelled.", "success");
                await loadInstance();
              } catch (err) {
                window.FlowUI.toast(err.message || "Could not cancel workflow instance.", "danger");
              }
            }
          });
        };
      }

      renderTimeline(histRes.data);
      renderFormData(inst.formData);
    } catch (err) {
      showAlert(err.message || "Failed to load workflow instance.");
    }
  }

  loadInstance();
});
