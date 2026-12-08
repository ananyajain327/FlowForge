/**
 * FlowForge Task Details Page (Phase 7)
 */
document.addEventListener("DOMContentLoaded", () => {
  window.FlowShell.init({
    activeId: "tasks",
    pageTitle: "Task Details"
  });

  const { escapeHtml, statusBadge, priorityBadge, formatDate } = window.FlowUI;
  const params = new URLSearchParams(window.location.search);
  const taskId = params.get("id");
  const currentUser = window.FlowAuth?.getUser() || null;
  const roles = currentUser?.roles || [];
  const isPrivileged = roles.includes("ADMIN") || roles.includes("MANAGER");

  function showAlert(message) {
    const el = document.getElementById("ff-td-alert");
    if (!el) return;
    if (!message) {
      el.classList.add("d-none");
      el.textContent = "";
      return;
    }
    el.textContent = message;
    el.classList.remove("d-none");
  }

  function renderFormData(formData) {
    const host = document.getElementById("ff-td-form-data");
    if (!host) return;
    const entries = Object.entries(formData || {});
    if (entries.length === 0) {
      host.innerHTML = `<div class="small text-muted">No form data attached to this request.</div>`;
      return;
    }
    host.innerHTML = `
      <dl class="row mb-0 small">
        ${entries
          .map(
            ([k, v]) => `
          <dt class="col-sm-5 text-secondary text-break mb-2">${escapeHtml(k)}</dt>
          <dd class="col-sm-7 fw-medium text-break mb-2">${v === null || v === undefined || v === "" ? '<span class="text-muted">—</span>' : escapeHtml(String(v))}</dd>
        `
          )
          .join("")}
      </dl>
    `;
  }

  function renderTimeline(activity) {
    const host = document.getElementById("ff-td-timeline");
    const countEl = document.getElementById("ff-td-activity-count");
    if (!host) return;
    const list = activity || [];
    if (countEl) countEl.textContent = `${list.length} event${list.length === 1 ? "" : "s"}`;

    if (list.length === 0) {
      host.innerHTML = `<div class="small text-muted">No activity recorded yet.</div>`;
      return;
    }

    host.innerHTML = list
      .map(
        (ev) => `
      <div class="ff-timeline-item">
        <div class="ff-timeline-dot ff-timeline-dot--info"></div>
        <div class="ff-timeline-content">
          <div class="d-flex justify-content-between align-items-center gap-2">
            <span class="fw-semibold small">${escapeHtml(ev.action.replace(/_/g, " "))}</span>
            <span class="text-muted" style="font-size: 0.75rem;">${escapeHtml(formatDate(ev.occurredAt))}</span>
          </div>
          <div class="small text-secondary mt-1">${escapeHtml(ev.details || "—")}</div>
          <div class="text-muted mt-1" style="font-size: 0.74rem;">Actor: ${escapeHtml(ev.actorName || "System")}</div>
        </div>
      </div>
    `
      )
      .join("");
  }

  function renderComments(comments) {
    const host = document.getElementById("ff-td-comments-host");
    const countEl = document.getElementById("ff-td-comment-count");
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

  async function openReassignModal(task) {
    try {
      const usersRes = await window.FlowApi.listUsers({ active: true, page: 0, size: 50 });
      const users = usersRes.data?.items || [];
      const options = users
        .map((u) => `<option value="${escapeHtml(u.id)}">${escapeHtml(u.fullName)} (${escapeHtml(u.email)})</option>`)
        .join("");

      window.FlowUI.openModal({
        title: `Reassign ${task.taskNumber}`,
        bodyHtml: `
          <div class="mb-3">
            <label for="ff-reassign-user" class="ff-form-label">Assign to User</label>
            <select id="ff-reassign-user" class="form-select ff-form-select">${options}</select>
          </div>
          <div class="mb-0">
            <label for="ff-reassign-notes" class="ff-form-label">Notes (Optional)</label>
            <input type="text" id="ff-reassign-notes" class="form-control ff-form-control" maxlength="500">
          </div>
        `,
        confirmLabel: "Assign Task",
        onConfirm: async (modal) => {
          const assigneeUserId = document.getElementById("ff-reassign-user").value;
          const notes = document.getElementById("ff-reassign-notes").value.trim() || null;
          try {
            await window.FlowApi.assignTask(task.id, { action: "ASSIGN", assigneeUserId, notes });
            modal.hide();
            window.FlowUI.toast("Task reassigned.", "success");
            await loadTask();
          } catch (err) {
            window.FlowUI.toast(err.message || "Could not reassign task.", "danger");
          }
        }
      });
    } catch (err) {
      window.FlowUI.toast(err.message || "Could not load organization users.", "danger");
    }
  }

  async function loadTask() {
    if (!taskId) {
      showAlert("No task ID specified in the URL.");
      return;
    }

    showAlert("");
    try {
      const [res, appRes, slaRes, escRes] = await Promise.all([
        window.FlowApi.getTask(taskId),
        window.FlowApi.getTaskApprovalDetails(taskId).catch(() => null),
        window.FlowApi.getTaskSla(taskId).catch(() => null),
        window.FlowApi.getTaskEscalations(taskId).catch(() => null)
      ]);
      const t = res.data;
      const app = appRes?.data || null;
      const sla = slaRes?.data || null;
      const escalations = escRes?.data || [];

      const hintEl = document.getElementById("ff-td-action-hint");
      if (hintEl && app) {
        hintEl.innerHTML = `Policy: <strong>${escapeHtml(app.policy)}</strong> (${app.approvedCount}/${app.requiredApprovals} approved) • Status: ${statusBadge(app.policyStatus)}`;
      }

      document.getElementById("ff-td-title").textContent = `${t.taskNumber} — ${t.title}`;
      document.getElementById("ff-td-subtitle").textContent = t.description || `${t.workflowName} • ${t.stepName}`;
      document.getElementById("ff-td-priority-badge").innerHTML = priorityBadge(t.priority);
      document.getElementById("ff-td-status-badge").innerHTML =
        statusBadge(t.status) + (t.overdue ? ' <span class="ff-badge ff-badge-danger ms-1">Overdue</span>' : "");

      document.getElementById("ff-td-workflow").textContent = t.workflowName;
      document.getElementById("ff-td-step").textContent = `Step: ${t.stepName} (${t.stepKey})`;
      document.getElementById("ff-td-assignee").textContent = t.assignedUserName || "Unassigned";
      document.getElementById("ff-td-role").textContent = t.assignedRoleName ? `Queue Role: ${t.assignedRoleName}` : "Direct user assignment";
      document.getElementById("ff-td-requester").textContent = t.requesterName || "—";
      document.getElementById("ff-td-dept").textContent = t.departmentName || "No department";
      document.getElementById("ff-td-due").textContent = t.dueAt ? formatDate(t.dueAt) : "No deadline";
      document.getElementById("ff-td-created").textContent = `Created ${formatDate(t.createdAt)}`;

      const isOpen = t.status === "PENDING" || t.status === "IN_PROGRESS";
      const isMine = currentUser && t.assignedUserId === currentUser.id;

      const claimBtn = document.getElementById("ff-td-claim-btn");
      claimBtn?.classList.toggle("d-none", !(isOpen && !t.assignedUserId));
      if (claimBtn) {
        claimBtn.onclick = async () => {
          try {
            await window.FlowApi.assignTask(t.id, { action: "CLAIM" });
            window.FlowUI.toast("Task claimed.", "success");
            await loadTask();
          } catch (err) {
            window.FlowUI.toast(err.message || "Could not claim task.", "danger");
          }
        };
      }

      const startBtn = document.getElementById("ff-td-start-btn");
      startBtn?.classList.toggle("d-none", !(t.status === "PENDING" && (isMine || isPrivileged)));
      if (startBtn) {
        startBtn.onclick = async () => {
          try {
            await window.FlowApi.updateTaskStatus(t.id, { status: "IN_PROGRESS" });
            window.FlowUI.toast("Task marked as In Progress.", "success");
            await loadTask();
          } catch (err) {
            window.FlowUI.toast(err.message || "Could not update task status.", "danger");
          }
        };
      }

      const pendingBtn = document.getElementById("ff-td-pending-btn");
      pendingBtn?.classList.toggle("d-none", !(t.status === "IN_PROGRESS" && (isMine || isPrivileged)));
      if (pendingBtn) {
        pendingBtn.onclick = async () => {
          try {
            await window.FlowApi.updateTaskStatus(t.id, { status: "PENDING" });
            window.FlowUI.toast("Task returned to Pending.", "success");
            await loadTask();
          } catch (err) {
            window.FlowUI.toast(err.message || "Could not update task status.", "danger");
          }
        };
      }

      const releaseBtn = document.getElementById("ff-td-release-btn");
      releaseBtn?.classList.toggle("d-none", !(isOpen && t.assignedUserId && t.assignedRoleName && (isMine || isPrivileged)));
      if (releaseBtn) {
        releaseBtn.onclick = async () => {
          try {
            await window.FlowApi.assignTask(t.id, { action: "RELEASE" });
            window.FlowUI.toast("Task released back to role queue.", "success");
            await loadTask();
          } catch (err) {
            window.FlowUI.toast(err.message || "Could not release task.", "danger");
          }
        };
      }

      const reassignBtn = document.getElementById("ff-td-reassign-btn");
      reassignBtn?.classList.toggle("d-none", !(isOpen && isPrivileged));
      if (reassignBtn) {
        reassignBtn.onclick = () => openReassignModal(t);
      }

      // Phase 8 Approval Decision Actions
      const canAct = Boolean(app?.canAct);
      const approveBtn = document.getElementById("ff-td-approve-btn");
      const rejectBtn = document.getElementById("ff-td-reject-btn");
      const sendbackBtn = document.getElementById("ff-td-sendback-btn");
      const reqinfoBtn = document.getElementById("ff-td-reqinfo-btn");
      const delegateBtn = document.getElementById("ff-td-delegate-btn");

      approveBtn?.classList.toggle("d-none", !canAct);
      rejectBtn?.classList.toggle("d-none", !canAct);
      sendbackBtn?.classList.toggle("d-none", !canAct);
      reqinfoBtn?.classList.toggle("d-none", !canAct);
      delegateBtn?.classList.toggle("d-none", !(canAct && app?.allowDelegation));

      if (approveBtn) {
        approveBtn.onclick = () => {
          window.FlowUI.openModal({
            title: `Approve ${t.taskNumber}`,
            bodyHtml: `
              <div class="mb-3">
                <label for="ff-app-comments" class="ff-form-label">Approval Comments (Optional)</label>
                <textarea id="ff-app-comments" class="form-control ff-form-control" rows="3" maxlength="2000" placeholder="Reviewed and approved."></textarea>
              </div>
              <div class="form-check">
                <input class="form-check-input" type="checkbox" id="ff-app-internal">
                <label class="form-check-label small" for="ff-app-internal">Internal-only comment (hidden from requester)</label>
              </div>
            `,
            confirmLabel: "Confirm Approve",
            onConfirm: async (modal) => {
              try {
                await window.FlowApi.approveTask(t.id, {
                  comments: document.getElementById("ff-app-comments").value.trim() || null,
                  internalOnly: Boolean(document.getElementById("ff-app-internal").checked)
                });
                modal.hide();
                window.FlowUI.toast("Task approved.", "success");
                await loadTask();
              } catch (err) {
                window.FlowUI.toast(err.message || "Failed to approve task.", "danger");
              }
            }
          });
        };
      }

      if (rejectBtn) {
        rejectBtn.onclick = () => {
          window.FlowUI.openModal({
            title: `Reject ${t.taskNumber}`,
            bodyHtml: `
              <div class="mb-3">
                <label for="ff-rej-reason" class="ff-form-label">Rejection Reason <span class="text-danger">*</span></label>
                <textarea id="ff-rej-reason" class="form-control ff-form-control" rows="2" maxlength="1000" required placeholder="Explain why this request is rejected"></textarea>
              </div>
              <div class="mb-0">
                <label for="ff-rej-comments" class="ff-form-label">Additional Comments (Optional)</label>
                <textarea id="ff-rej-comments" class="form-control ff-form-control" rows="2" maxlength="2000"></textarea>
              </div>
            `,
            confirmLabel: "Confirm Reject",
            confirmClass: "ff-btn-danger",
            onConfirm: async (modal) => {
              const reason = document.getElementById("ff-rej-reason").value.trim();
              if (!reason) {
                window.FlowUI.toast("Rejection reason is required.", "warning");
                return;
              }
              try {
                await window.FlowApi.rejectTask(t.id, {
                  reason,
                  comments: document.getElementById("ff-rej-comments").value.trim() || null,
                  internalOnly: false
                });
                modal.hide();
                window.FlowUI.toast("Task rejected.", "success");
                await loadTask();
              } catch (err) {
                window.FlowUI.toast(err.message || "Failed to reject task.", "danger");
              }
            }
          });
        };
      }

      if (sendbackBtn) {
        sendbackBtn.onclick = () => {
          window.FlowUI.openModal({
            title: `Send Back ${t.taskNumber}`,
            bodyHtml: `
              <div class="mb-3">
                <label for="ff-sb-reason" class="ff-form-label">Correction Reason <span class="text-danger">*</span></label>
                <textarea id="ff-sb-reason" class="form-control ff-form-control" rows="2" maxlength="1000" required placeholder="e.g. Please attach vendor quotation"></textarea>
              </div>
              <div class="mb-0">
                <label for="ff-sb-comments" class="ff-form-label">Comments (Optional)</label>
                <textarea id="ff-sb-comments" class="form-control ff-form-control" rows="2" maxlength="2000"></textarea>
              </div>
            `,
            confirmLabel: "Send Back to Requester",
            onConfirm: async (modal) => {
              const reason = document.getElementById("ff-sb-reason").value.trim();
              if (!reason) {
                window.FlowUI.toast("Reason is required.", "warning");
                return;
              }
              try {
                await window.FlowApi.sendBackTask(t.id, {
                  reason,
                  comments: document.getElementById("ff-sb-comments").value.trim() || null
                });
                modal.hide();
                window.FlowUI.toast("Sent back to requester.", "success");
                await loadTask();
              } catch (err) {
                window.FlowUI.toast(err.message || "Failed to send back.", "danger");
              }
            }
          });
        };
      }

      if (reqinfoBtn) {
        reqinfoBtn.onclick = () => {
          window.FlowUI.openModal({
            title: `Request Information — ${t.taskNumber}`,
            bodyHtml: `
              <div class="mb-3">
                <label for="ff-ri-reason" class="ff-form-label">Information Needed <span class="text-danger">*</span></label>
                <textarea id="ff-ri-reason" class="form-control ff-form-control" rows="2" maxlength="1000" required placeholder="Specify what details the requester must provide"></textarea>
              </div>
            `,
            confirmLabel: "Request Information",
            onConfirm: async (modal) => {
              const reason = document.getElementById("ff-ri-reason").value.trim();
              if (!reason) {
                window.FlowUI.toast("Reason is required.", "warning");
                return;
              }
              try {
                await window.FlowApi.requestTaskInformation(t.id, { reason, comments: null });
                modal.hide();
                window.FlowUI.toast("Information requested from requester.", "success");
                await loadTask();
              } catch (err) {
                window.FlowUI.toast(err.message || "Failed to request information.", "danger");
              }
            }
          });
        };
      }

      if (delegateBtn) {
        delegateBtn.onclick = async () => {
          try {
            const usersRes = await window.FlowApi.listTaskDelegationCandidates(t.id);
            const users = usersRes.data || [];
            if (users.length === 0) {
              window.FlowUI.toast("No eligible active delegation targets are available for this task.", "warning");
              return;
            }
            const options = users
              .map((u) => `<option value="${escapeHtml(u.id)}">${escapeHtml(u.fullName)} (${escapeHtml(u.email)})</option>`)
              .join("");

            window.FlowUI.openModal({
              title: `Delegate ${t.taskNumber}`,
              bodyHtml: `
                <div class="mb-3">
                  <label for="ff-del-user" class="ff-form-label">Delegate To</label>
                  <select id="ff-del-user" class="form-select ff-form-select">${options}</select>
                  <div class="form-text">Only active users eligible for this task's role/department scope are shown.</div>
                </div>
                <div class="mb-0">
                  <label for="ff-del-reason" class="ff-form-label">Reason (Optional)</label>
                  <input type="text" id="ff-del-reason" class="form-control ff-form-control" maxlength="1000">
                </div>
              `,
              confirmLabel: "Delegate Task",
              onConfirm: async (modal) => {
                const targetUserId = document.getElementById("ff-del-user").value;
                const reason = document.getElementById("ff-del-reason").value.trim() || null;
                try {
                  await window.FlowApi.delegateTask(t.id, { targetUserId, reason });
                  modal.hide();
                  window.FlowUI.toast("Task delegated.", "success");
                  await loadTask();
                } catch (err) {
                  window.FlowUI.toast(err.message || "Failed to delegate task.", "danger");
                }
              }
            });
          } catch (err) {
            window.FlowUI.toast(err.message || "Could not load delegation candidates.", "danger");
          }
        };
      }

      // Phase 9 SLA Status Card
      const slaCard = document.getElementById("ff-td-sla-card");
      if (slaCard && sla) {
        slaCard.classList.remove("d-none");
        const formatSec = (s) => {
          const abs = Math.abs(s || 0);
          const h = Math.floor(abs / 3600);
          const m = Math.floor((abs % 3600) / 60);
          return h > 0 ? `${h}h ${m}m` : `${m}m`;
        };
        document.getElementById("ff-td-sla-badge").innerHTML = statusBadge(sla.status);
        document.getElementById("ff-td-sla-due").textContent = formatDate(sla.dueAt);
        document.getElementById("ff-td-sla-elapsed").textContent = formatSec(sla.elapsedSeconds);
        const remEl = document.getElementById("ff-td-sla-remaining");
        if (sla.status === "COMPLETED") {
          remEl.textContent = sla.withinSla ? "Completed within SLA" : "Completed (Breached)";
        } else if (sla.status === "PAUSED") {
          remEl.textContent = "Paused awaiting information";
        } else {
          remEl.textContent = sla.remainingSeconds < 0
            ? `Overdue by ${formatSec(sla.remainingSeconds)}`
            : `${formatSec(sla.remainingSeconds)} remaining`;
          remEl.classList.toggle("text-danger", sla.remainingSeconds < 0);
        }
        document.getElementById("ff-td-sla-esc-level").textContent = `Level ${sla.currentEscalationLevel}`;
        const escHost = document.getElementById("ff-td-sla-esc-list");
        if (escHost) {
          escHost.innerHTML = escalations.length === 0
            ? ""
            : escalations
                .map((e) => `<div class="small text-danger">• Level ${escapeHtml(e.escalationLevel)} (${escapeHtml(e.targetType)}): ${escapeHtml(e.notes)} — ${escapeHtml(formatDate(e.escalatedAt))}</div>`)
                .join("");
        }
      }

      // Render decisions & delegations
      const decHost = document.getElementById("ff-td-decisions-host");
      const decCount = document.getElementById("ff-td-decision-count");
      const decisions = app?.decisions || [];
      if (decCount) decCount.textContent = `${decisions.length} decision${decisions.length === 1 ? "" : "s"}`;
      if (decHost) {
        if (decisions.length === 0) {
          decHost.innerHTML = `<div class="small text-muted">No approval decisions recorded yet.</div>`;
        } else {
          decHost.innerHTML = decisions
            .map(
              (d) => `
            <div class="p-2 mb-2 border rounded bg-light">
              <div class="d-flex justify-content-between align-items-center">
                <span class="fw-semibold small">${escapeHtml(d.approverName)} — ${statusBadge(d.decision)}</span>
                <span class="text-muted" style="font-size: 0.74rem;">${escapeHtml(formatDate(d.decidedAt))}</span>
              </div>
              ${d.reason ? `<div class="small text-danger mt-1">Reason: ${escapeHtml(d.reason)}</div>` : ""}
              ${d.comments ? `<div class="small text-secondary mt-1">${escapeHtml(d.comments)}</div>` : ""}
            </div>
          `
            )
            .join("");
        }
      }

      const reqLink = document.getElementById("ff-td-req-link");
      if (reqLink && t.requestId) {
        reqLink.href = `request-detail.html?requestId=${encodeURIComponent(t.requestId)}`;
        reqLink.classList.remove("d-none");
      }

      const aiAssistBtn = document.getElementById("ff-td-ai-assist-btn");
      if (aiAssistBtn && t.requestId) {
        aiAssistBtn.classList.remove("d-none");
        aiAssistBtn.onclick = async () => {
          const card = document.getElementById("ff-td-ai-assist-card");
          if (!card) return;
          aiAssistBtn.disabled = true;
          aiAssistBtn.textContent = "Analyzing...";
          card.classList.remove("d-none");
          card.innerHTML = '<div class="ff-card-body small text-muted">Generating advisory AI summary (human approval required)...</div>';
          try {
            const res = await window.FlowApi.aiAssistRequest(t.requestId, t.id);
            const d = res.data;
            card.innerHTML = `
              <div class="ff-card-header d-flex justify-content-between align-items-center">
                <span class="fw-bold small">&#10024; AI Approval Assist (Advisory Only)</span>
                <span class="ff-badge ${d.mockMode ? "ff-badge-warning" : "ff-badge-blue"}">
                  ${escapeHtml(d.mockMode ? "Mock Dev Mode" : `${d.provider || "AI"} • ${d.model || ""}`)}
                </span>
              </div>
              <div class="ff-card-body">
                <p class="small mb-2">${escapeHtml(d.summary || "")}</p>
                ${(d.facts || []).length ? `<div class="small fw-semibold mb-1">Review Checklist</div><ul class="small mb-2">${d.facts.map((f) => `<li>${escapeHtml(f)}</li>`).join("")}</ul>` : ""}
                ${(d.potentialConcerns || []).length ? `<div class="small fw-semibold text-warning mb-1">Risks &amp; SLA Signals</div><ul class="small mb-2">${d.potentialConcerns.map((r) => `<li>${escapeHtml(r)}</li>`).join("")}</ul>` : ""}
                <div class="small text-secondary"><strong>Advisory Note:</strong> ${escapeHtml(d.decisionSupportSuggestion || d.requiredAction || "Review details and decide manually.")}</div>
              </div>
            `;
          } catch (err) {
            card.innerHTML = `<div class="ff-card-body small text-danger">${escapeHtml(err.message || "AI Assist failed.")}</div>`;
          } finally {
            aiAssistBtn.disabled = false;
            aiAssistBtn.textContent = "✨ AI Assist";
          }
        };
      }

      renderFormData(t.formData);
      renderTimeline(t.activity);
      renderComments(t.comments);

      const commentForm = document.getElementById("ff-td-comment-form");
      if (commentForm) {
        commentForm.onsubmit = async (e) => {
          e.preventDefault();
          const input = document.getElementById("ff-td-comment-input");
          const body = input.value.trim();
          if (!body) return;
          try {
            await window.FlowApi.addTaskComment(t.id, body);
            input.value = "";
            window.FlowUI.toast("Comment posted.", "success");
            await loadTask();
          } catch (err) {
            window.FlowUI.toast(err.message || "Failed to post comment.", "danger");
          }
        };
      }
    } catch (err) {
      showAlert(err.message || "Failed to load task details.");
    }
  }

  loadTask();
});
