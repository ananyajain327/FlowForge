/**
 * FlowForge Request & Workflow Instance Detail Page (Phase 6 + Phase 7)
 */
document.addEventListener("DOMContentLoaded", () => {
  window.FlowShell.init({
    activeId: "requests",
    pageTitle: "Request Details"
  });

  const { escapeHtml, statusBadge, priorityBadge, formatDate } = window.FlowUI;
  const params = new URLSearchParams(window.location.search);
  const requestId = params.get("requestId");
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

  function eventBadgeClass(type) {
    if (type.includes("COMPLETED") || type.includes("APPROVED")) return "ff-timeline-dot--success";
    if (type.includes("FAILED") || type.includes("CANCELLED") || type.includes("REJECTED")) return "ff-timeline-dot--danger";
    if (type.includes("APPROVAL") || type.includes("WAITING")) return "ff-timeline-dot--warning";
    return "ff-timeline-dot--info";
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
        <div class="ff-timeline-dot ${eventBadgeClass(ev.eventType || ev.action || "")}"></div>
        <div class="ff-timeline-content">
          <div class="d-flex flex-wrap justify-content-between align-items-center gap-2">
            <span class="fw-semibold small">${escapeHtml((ev.eventType || ev.action || "EVENT").replace(/_/g, " "))}</span>
            <span class="text-muted" style="font-size: 0.75rem;">${escapeHtml(formatDate(ev.occurredAt))}</span>
          </div>
          <div class="small text-secondary mt-1">${escapeHtml(ev.description || ev.details || "—")}</div>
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

  function renderTasks(tasks) {
    const host = document.getElementById("ff-req-tasks-host");
    const countEl = document.getElementById("ff-req-task-count");
    if (!host) return;
    const list = tasks || [];
    if (countEl) countEl.textContent = `${list.length} task${list.length === 1 ? "" : "s"}`;

    if (list.length === 0) {
      host.innerHTML = `<div class="small text-muted">No tasks generated for this request yet.</div>`;
      return;
    }

    host.innerHTML = list
      .map(
        (t) => `
      <div class="p-2 mb-2 border rounded bg-light d-flex justify-content-between align-items-center gap-2">
        <div>
          <div class="fw-semibold small"><code>${escapeHtml(t.taskNumber)}</code> — ${escapeHtml(t.title)}</div>
          <div class="text-muted" style="font-size: 0.78rem;">
            Assignee: ${escapeHtml(t.assignedUserName || (t.assignedRoleName ? `Role: ${t.assignedRoleName}` : "Unassigned"))}
            ${t.dueAt ? `• Due ${escapeHtml(formatDate(t.dueAt))}` : ""}
          </div>
        </div>
        <div class="d-flex align-items-center gap-1">
          ${priorityBadge(t.priority)}
          ${statusBadge(t.status)}
          <a href="task-detail.html?id=${encodeURIComponent(t.id)}" class="ff-btn ff-btn-outline ff-btn-sm">Open</a>
        </div>
      </div>
    `
      )
      .join("");
  }

  function renderComments(comments) {
    const host = document.getElementById("ff-req-comments-host");
    const countEl = document.getElementById("ff-req-comment-count");
    if (!host) return;
    const list = comments || [];
    if (countEl) countEl.textContent = `${list.length}`;

    if (list.length === 0) {
      host.innerHTML = `<div class="small text-muted">No comments yet.</div>`;
      return;
    }

    host.innerHTML = list
      .map(
        (c) => `
      <div class="p-2 mb-2 border rounded bg-light">
        <div class="d-flex justify-content-between align-items-center mb-1">
          <span class="fw-semibold small">${escapeHtml(c.authorName)}</span>
          <span class="text-muted" style="font-size: 0.74rem;">${escapeHtml(formatDate(c.createdAt))}</span>
        </div>
        <div class="small">${escapeHtml(c.body)}</div>
      </div>
    `
      )
      .join("");
  }

  function formatBytes(bytes) {
    if (!bytes && bytes !== 0) return "";
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  }

  async function renderAttachments(requestId) {
    const host = document.getElementById("ff-req-att-host");
    const countEl = document.getElementById("ff-req-att-count");
    const form = document.getElementById("ff-req-att-form");
    if (!host) return;
    if (form) form.classList.remove("d-none");

    try {
      const res = await window.FlowApi.listRequestAttachments(requestId);
      const list = res?.data || [];
      if (countEl) countEl.textContent = `${list.length} file(s)`;
      if (list.length === 0) {
        host.innerHTML = `<div class="small text-muted">No attachments uploaded yet.</div>`;
      } else {
        const currentUserId = window.FlowAuth?.getUser()?.id;
        host.innerHTML = list.map((att) => `
          <div class="p-2 mb-2 border rounded bg-light d-flex justify-content-between align-items-center gap-2">
            <div class="text-truncate">
              <div class="fw-semibold small text-truncate">${escapeHtml(att.originalFilename)}</div>
              <div class="text-muted" style="font-size: 0.74rem;">
                ${escapeHtml(formatBytes(att.fileSize))} • ${escapeHtml(att.uploadedByName)} • ${escapeHtml(formatDate(att.createdAt))}
              </div>
            </div>
            <div class="d-flex gap-1 flex-shrink-0">
              <button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-att-download" data-att-id="${escapeHtml(att.id)}" data-att-name="${escapeHtml(att.originalFilename)}">Download</button>
              ${(currentUserId === att.uploadedById || window.FlowAuth?.hasRole?.("ADMIN") || window.FlowAuth?.hasRole?.("MANAGER"))
                ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm text-danger ff-att-delete" data-att-id="${escapeHtml(att.id)}">Delete</button>`
                : ""}
            </div>
          </div>
        `).join("");

        host.querySelectorAll(".ff-att-download").forEach((btn) => {
          btn.addEventListener("click", async () => {
            try {
              await window.FlowApi.downloadRequestAttachment(requestId, btn.dataset.attId, btn.dataset.attName);
            } catch (err) {
              window.FlowUI.toast(err.message || "Failed to download attachment.", "danger");
            }
          });
        });

        host.querySelectorAll(".ff-att-delete").forEach((btn) => {
          btn.addEventListener("click", async () => {
            try {
              await window.FlowApi.deleteRequestAttachment(requestId, btn.dataset.attId);
              window.FlowUI.toast("Attachment deleted.", "success");
              await renderAttachments(requestId);
            } catch (err) {
              window.FlowUI.toast(err.message || "Failed to delete attachment.", "danger");
            }
          });
        });
      }
    } catch {
      host.innerHTML = `<div class="small text-muted">Unable to load attachments.</div>`;
    }

    if (form) {
      form.onsubmit = async (e) => {
        e.preventDefault();
        const input = document.getElementById("ff-req-att-input");
        const file = input?.files?.[0];
        if (!file) return;
        try {
          await window.FlowApi.uploadRequestAttachment(requestId, file);
          input.value = "";
          window.FlowUI.toast("Attachment uploaded.", "success");
          await renderAttachments(requestId);
        } catch (err) {
          window.FlowUI.toast(err.message || "Failed to upload attachment.", "danger");
        }
      };
    }
  }

  async function loadRequestMode(id) {
    const [res, appHistRes, revRes] = await Promise.all([
      window.FlowApi.getRequest(id),
      window.FlowApi.getRequestApprovalHistory(id).catch(() => null),
      window.FlowApi.getRequestRevisions(id).catch(() => null)
    ]);
    const req = res.data;

    document.getElementById("ff-inst-title").textContent = `${req.requestNumber} — ${req.title}`;
    document.getElementById("ff-inst-subtitle").textContent = req.description || `${req.workflowName} (${req.workflowCode})`;
    document.getElementById("ff-inst-status-badge").innerHTML = statusBadge(req.status);
    document.getElementById("ff-inst-workflow").textContent = req.workflowName;
    document.getElementById("ff-inst-version").textContent = req.versionNumber ? `Version v${req.versionNumber}` : "Draft (not yet pinned)";
    document.getElementById("ff-inst-current-step").textContent = req.currentStepName || (req.status === "DRAFT" ? "Draft" : "—");
    document.getElementById("ff-inst-step-type").textContent = req.currentStepKey ? `Step: ${req.currentStepKey}` : "No active step";
    document.getElementById("ff-inst-initiator").textContent = req.requesterName;
    document.getElementById("ff-inst-dept").textContent = req.departmentName || "No department";
    document.getElementById("ff-inst-started").textContent = req.submittedAt ? `Submitted ${formatDate(req.submittedAt)}` : "Not yet submitted";
    document.getElementById("ff-inst-completed").textContent = req.completedAt ? `Completed ${formatDate(req.completedAt)}` : `Updated ${formatDate(req.updatedAt)}`;

    const submitBtn = document.getElementById("ff-req-submit-btn");
    if (submitBtn) {
      submitBtn.classList.toggle("d-none", req.status !== "DRAFT");
      submitBtn.onclick = () => {
        window.FlowUI.confirmAction({
          title: "Submit Draft Request",
          message: `Submit ${req.requestNumber} to start workflow execution?`,
          confirmLabel: "Submit",
          confirmClass: "ff-btn-primary",
          onConfirm: async (modal) => {
            try {
              await window.FlowApi.submitRequestDraft(req.id);
              modal.hide();
              window.FlowUI.toast("Request submitted.", "success");
              await load();
            } catch (err) {
              window.FlowUI.toast(err.message || "Could not submit draft.", "danger");
            }
          }
        });
      };
    }

    const cancelBtn = document.getElementById("ff-inst-cancel-btn");
    if (cancelBtn) {
      const canCancel = ["DRAFT", "SUBMITTED", "IN_PROGRESS", "WAITING_FOR_APPROVAL"].includes(req.status);
      cancelBtn.classList.toggle("d-none", !canCancel);
      cancelBtn.onclick = () => {
        window.FlowUI.confirmAction({
          title: "Cancel Request",
          message: `Cancel ${req.requestNumber}? Active workflow execution and open tasks will be cancelled.`,
          confirmLabel: "Cancel Request",
          confirmClass: "ff-btn-danger",
          onConfirm: async (modal) => {
            try {
              await window.FlowApi.cancelRequest(req.id, "Cancelled from request detail page");
              modal.hide();
              window.FlowUI.toast("Request cancelled.", "success");
              await load();
            } catch (err) {
              window.FlowUI.toast(err.message || "Could not cancel request.", "danger");
            }
          }
        });
      };
    }

    const resubmitBtn = document.getElementById("ff-req-resubmit-btn");
    if (resubmitBtn) {
      const needsResubmit = req.status === "CHANGES_REQUESTED" || req.status === "INFORMATION_REQUESTED";
      resubmitBtn.classList.toggle("d-none", !needsResubmit);
      resubmitBtn.onclick = () => {
        const entries = Object.entries(req.formData || {});
        const fieldsHtml = entries
          .map(
            ([k, v]) => `
          <div class="mb-2">
            <label class="ff-form-label small">${escapeHtml(k)}</label>
            <input type="text" class="form-control ff-form-control form-control-sm ff-resubmit-field" data-key="${escapeHtml(k)}" value="${escapeHtml(v ?? "")}">
          </div>
        `
          )
          .join("");

        window.FlowUI.openModal({
          title: `Resubmit ${req.requestNumber}`,
          bodyHtml: `
            <p class="small text-secondary mb-3">Update any requested details and add a note for the approvers.</p>
            ${fieldsHtml}
            <div class="mb-0 mt-2">
              <label for="ff-resubmit-notes" class="ff-form-label">Response / Correction Notes</label>
              <textarea id="ff-resubmit-notes" class="form-control ff-form-control" rows="2" maxlength="1000" placeholder="Updated requested details"></textarea>
            </div>
          `,
          confirmLabel: "Resubmit Request",
          onConfirm: async (modal) => {
            const updatedData = {};
            document.querySelectorAll(".ff-resubmit-field").forEach((el) => {
              updatedData[el.dataset.key] = el.value;
            });
            const notes = document.getElementById("ff-resubmit-notes").value.trim() || null;
            try {
              await window.FlowApi.resubmitRequest(req.id, { formData: updatedData, notes });
              modal.hide();
              window.FlowUI.toast("Request resubmitted.", "success");
              await load();
            } catch (err) {
              window.FlowUI.toast(err.message || "Failed to resubmit request.", "danger");
            }
          }
        });
      };
    }

    const combinedTimeline =
      req.executionHistory && req.executionHistory.length > 0 ? req.executionHistory : req.activity;
    renderTimeline(combinedTimeline);
    renderFormData(req.formData);
    renderTasks(req.tasks);
    renderComments(req.comments);

    // Phase 8 Approval History & Revisions
    const appHost = document.getElementById("ff-req-app-history-host");
    const appCount = document.getElementById("ff-req-app-count");
    const appList = appHistRes?.data || [];
    if (appCount) appCount.textContent = `${appList.length} decision${appList.length === 1 ? "" : "s"}`;
    if (appHost) {
      appHost.innerHTML = appList.length === 0
        ? `<div class="small text-muted">No approval decisions recorded yet.</div>`
        : appList
            .map(
              (d) => `
            <div class="p-2 mb-2 border rounded bg-light">
              <div class="d-flex justify-content-between align-items-center">
                <span class="fw-semibold small">${escapeHtml(d.approverName)} (${escapeHtml(d.stepName)}) — ${statusBadge(d.decision)}</span>
                <span class="text-muted" style="font-size: 0.74rem;">${escapeHtml(formatDate(d.decidedAt))}</span>
              </div>
              ${d.reason ? `<div class="small text-danger mt-1">Reason: ${escapeHtml(d.reason)}</div>` : ""}
              ${d.comments ? `<div class="small text-secondary mt-1">${escapeHtml(d.comments)}</div>` : ""}
            </div>
          `
            )
            .join("");
    }

    const revHost = document.getElementById("ff-req-revisions-host");
    const revCount = document.getElementById("ff-req-rev-count");
    const revList = revRes?.data || [];
    if (revCount) revCount.textContent = `${revList.length} revision${revList.length === 1 ? "" : "s"}`;
    if (revHost) {
      revHost.innerHTML = revList.length === 0
        ? `<div class="small text-muted">No revisions recorded yet.</div>`
        : revList
            .map(
              (r) => `
            <div class="p-2 mb-2 border rounded bg-light">
              <div class="d-flex justify-content-between align-items-center">
                <span class="fw-semibold small">Revision #${escapeHtml(r.revisionNumber)} by ${escapeHtml(r.submittedByName)}</span>
                <span class="text-muted" style="font-size: 0.74rem;">${escapeHtml(formatDate(r.createdAt))}</span>
              </div>
              ${r.notes ? `<div class="small text-secondary mt-1">${escapeHtml(r.notes)}</div>` : ""}
            </div>
          `
            )
            .join("");
    }

    const printBtn = document.getElementById("ff-req-print-btn");
    if (printBtn) {
      printBtn.onclick = () => window.print();
    }

    const commentForm = document.getElementById("ff-req-comment-form");
    if (commentForm) {
      commentForm.classList.remove("d-none");
      commentForm.onsubmit = async (e) => {
        e.preventDefault();
        const input = document.getElementById("ff-req-comment-input");
        const body = input.value.trim();
        if (!body) return;
        try {
          await window.FlowApi.addRequestComment(req.id, body);
          input.value = "";
          window.FlowUI.toast("Comment posted.", "success");
          await load();
        } catch (err) {
          window.FlowUI.toast(err.message || "Failed to post comment.", "danger");
        }
      };
    }

    await renderAttachments(req.id);
  }

  async function loadInstanceMode(id) {
    const [instRes, histRes, stepRes] = await Promise.all([
      window.FlowApi.getWorkflowInstance(id),
      window.FlowApi.getWorkflowInstanceHistory(id),
      window.FlowApi.getWorkflowInstanceCurrentStep(id)
    ]);
    const inst = instRes.data;
    const step = stepRes.data;

    document.getElementById("ff-inst-title").textContent = inst.workflowName;
    document.getElementById("ff-inst-subtitle").textContent = `${inst.workflowCode} • Instance ${inst.id}`;
    document.getElementById("ff-inst-status-badge").innerHTML = statusBadge(inst.status);
    document.getElementById("ff-inst-workflow").textContent = inst.workflowName;
    document.getElementById("ff-inst-version").textContent = `v${inst.versionNumber}`;
    document.getElementById("ff-inst-current-step").textContent = inst.currentStepName || "—";
    document.getElementById("ff-inst-step-type").textContent = step?.stepType ? `Type: ${step.stepType}` : "No active step";
    document.getElementById("ff-inst-initiator").textContent = inst.initiatedByName;
    document.getElementById("ff-inst-dept").textContent = "—";
    document.getElementById("ff-inst-started").textContent = `Started ${formatDate(inst.startedAt)}`;
    document.getElementById("ff-inst-completed").textContent = inst.completedAt ? formatDate(inst.completedAt) : "In progress";

    renderTimeline(histRes.data);
    renderFormData(inst.formData);
  }

  async function load() {
    showAlert("");
    const summaryBtn = document.getElementById("ff-ai-summary-btn");
    if (summaryBtn) {
      summaryBtn.classList.remove("d-none");
      summaryBtn.onclick = async () => {
        const card = document.getElementById("ff-ai-summary-card");
        if (!card) return;
        summaryBtn.disabled = true;
        summaryBtn.textContent = "Summarizing...";
        card.classList.remove("d-none");
        card.innerHTML = '<div class="ff-card-body small text-muted">Generating AI summary...</div>';
        try {
          const res = await window.FlowApi.aiSummarizeRequest(requestId);
          const d = res.data;
          card.innerHTML = `
            <div class="ff-card-header d-flex justify-content-between align-items-center">
              <span class="fw-bold small">&#10024; AI Request Summary</span>
              <span class="ff-badge ${d.mockMode ? "ff-badge-warning" : "ff-badge-blue"}">
                ${escapeHtml(d.mockMode ? "Mock Dev Mode" : `${d.provider || "AI"} • ${d.model || ""}`)}
              </span>
            </div>
            <div class="ff-card-body">
              <p class="small mb-2">${escapeHtml(d.summary || "")}</p>
              ${(d.facts || []).length ? `<div class="small fw-semibold mb-1">Key Facts</div><ul class="small mb-2">${d.facts.map((f) => `<li>${escapeHtml(f)}</li>`).join("")}</ul>` : ""}
              ${(d.potentialConcerns || []).length ? `<div class="small fw-semibold text-warning mb-1">Risks &amp; SLA Signals</div><ul class="small mb-2">${d.potentialConcerns.map((r) => `<li>${escapeHtml(r)}</li>`).join("")}</ul>` : ""}
              <div class="small text-secondary"><strong>Suggested Next Action:</strong> ${escapeHtml(d.requiredAction || d.decisionSupportSuggestion || "—")}</div>
            </div>
          `;
        } catch (err) {
          card.innerHTML = `<div class="ff-card-body small text-danger">${escapeHtml(err.message || "AI summary failed.")}</div>`;
        } finally {
          summaryBtn.disabled = false;
          summaryBtn.textContent = "✨ AI Summary";
        }
      };
    }

    try {
      if (requestId) {
        await loadRequestMode(requestId);
      } else if (instanceId) {
        await loadInstanceMode(instanceId);
      } else {
        showAlert("No request ID specified in the URL.");
      }
    } catch (err) {
      showAlert(err.message || "Failed to load request details.");
    }
  }

  load();
});
