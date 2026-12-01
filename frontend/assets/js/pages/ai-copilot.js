(() => {
  let activeConversationId = null;
  let currentDraft = null;
  let lastPrompt = "";
  let lastResponseText = "";

  document.addEventListener("DOMContentLoaded", () => {
    window.FlowShell.init({
      activeId: "ai",
      pageTitle: "AI Copilot"
    });

    loadAiStatus();
    loadConversations();
    loadWorkflowOptions();
    loadAdminUsage();

    document.getElementById("ai-mode-select")?.addEventListener("change", updateModeUi);
    document.getElementById("ai-send-btn")?.addEventListener("click", handleSend);
    document.getElementById("ai-new-conv-btn")?.addEventListener("click", () => {
      activeConversationId = null;
      document.getElementById("ai-messages-box").innerHTML = `<div class="text-muted small">Started a new conversation.</div>`;
    });

    document.querySelectorAll(".ai-example-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        document.getElementById("ai-mode-select").value = btn.dataset.mode;
        updateModeUi();
        document.getElementById("ai-prompt-input").value = btn.dataset.prompt;
      });
    });

    document.getElementById("ai-copy-btn")?.addEventListener("click", async () => {
      if (!lastResponseText) return;
      try {
        await navigator.clipboard.writeText(lastResponseText);
        window.FlowUI.toast("Copied AI response.", "success");
      } catch {
        window.FlowUI.toast("Clipboard copy unavailable.", "warning");
      }
    });

    document.getElementById("ai-retry-btn")?.addEventListener("click", () => {
      if (lastPrompt) {
        document.getElementById("ai-prompt-input").value = lastPrompt;
        handleSend();
      }
    });

    document.getElementById("ai-modify-btn")?.addEventListener("click", handleModifyDraft);
    document.getElementById("ai-discard-draft-btn")?.addEventListener("click", () => {
      currentDraft = null;
      document.getElementById("ai-draft-preview-card")?.classList.add("d-none");
    });
    document.getElementById("ai-accept-draft-btn")?.addEventListener("click", handleAcceptDraft);

    updateModeUi();
  });

  function updateModeUi() {
    const mode = document.getElementById("ai-mode-select")?.value;
    document.getElementById("ai-wf-select-wrap")?.classList.toggle("d-none", mode !== "WORKFLOW_EXPLAIN");
    const titles = {
      WORKFLOW_GENERATE: "AI Workflow Generator",
      CHAT: "AI Copilot Chat",
      WORKFLOW_EXPLAIN: "AI Workflow Explainer",
      ANALYTICS_INSIGHTS: "AI Analytics Insights"
    };
    const titleEl = document.getElementById("ai-workspace-title");
    if (titleEl) titleEl.textContent = titles[mode] || "AI Copilot";
  }

  async function loadAiStatus() {
    const badge = document.getElementById("ai-status-badge");
    if (!badge) return;
    try {
      const res = await window.FlowApi.getAiStatus();
      const s = res?.data;
      if (!s?.enabled) {
        badge.textContent = "AI Disabled";
        badge.className = "badge bg-danger";
      } else if (s.mockModeActive) {
        badge.textContent = `Mock / Dev Mode (${s.model})`;
        badge.className = "badge bg-warning text-dark";
      } else {
        badge.textContent = `Live AI: ${s.provider} (${s.model})`;
        badge.className = "badge bg-success";
      }
    } catch {
      badge.textContent = "Status unavailable";
    }
  }

  async function loadWorkflowOptions() {
    const sel = document.getElementById("ai-wf-select");
    if (!sel) return;
    try {
      const res = await window.FlowApi.listWorkflows({ size: 50 });
      const items = res?.data?.items || res?.data?.content || [];
      sel.innerHTML = items.map((w) => `<option value="${window.FlowUI.escapeHtml(w.id)}">${window.FlowUI.escapeHtml(w.name)}</option>`).join("");
    } catch {
      // Ignore if unauthorized
    }
  }

  async function loadConversations() {
    const listEl = document.getElementById("ai-conv-list");
    if (!listEl) return;
    try {
      const res = await window.FlowApi.listAiConversations({ page: 0, size: 15 });
      const items = res?.data?.content || [];
      if (items.length === 0) {
        listEl.innerHTML = `<div class="p-3 small text-muted">No saved conversations yet.</div>`;
        return;
      }
      const { escapeHtml } = window.FlowUI;
      listEl.innerHTML = items.map((c) => `
        <div class="list-group-item d-flex justify-content-between align-items-center gap-2">
          <button type="button" class="btn btn-link btn-sm p-0 text-start text-decoration-none text-truncate" data-conv-id="${escapeHtml(c.id)}">${escapeHtml(c.title)}</button>
          <button type="button" class="btn btn-sm text-danger p-0 border-0 bg-transparent" data-del-conv="${escapeHtml(c.id)}" title="Delete">✕</button>
        </div>
      `).join("");

      listEl.querySelectorAll("[data-conv-id]").forEach((btn) => {
        btn.addEventListener("click", () => openConversation(btn.dataset.convId));
      });
      listEl.querySelectorAll("[data-del-conv]").forEach((btn) => {
        btn.addEventListener("click", async () => {
          await window.FlowApi.deleteAiConversation(btn.dataset.delConv);
          if (activeConversationId === btn.dataset.delConv) activeConversationId = null;
          loadConversations();
        });
      });
    } catch {
      // Ignore
    }
  }

  async function openConversation(id) {
    activeConversationId = id;
    const res = await window.FlowApi.getAiMessages(id);
    const msgs = res?.data?.content || [];
    const box = document.getElementById("ai-messages-box");
    const { escapeHtml } = window.FlowUI;
    box.innerHTML = msgs.map((m) => `
      <div class="mb-2 p-2 rounded ${m.senderRole === "USER" ? "bg-white border" : "bg-teal-subtle border"}">
        <div class="small fw-bold">${escapeHtml(m.senderRole)} ${m.mock ? '<span class="badge bg-warning text-dark">Mock</span>' : ""}</div>
        <div class="small" style="white-space:pre-wrap;">${escapeHtml(m.content)}</div>
      </div>
    `).join("");
  }

  function appendMessage(role, text, isMock) {
    const box = document.getElementById("ai-messages-box");
    const { escapeHtml } = window.FlowUI;
    if (box.querySelector(".text-muted")) box.innerHTML = "";
    const div = document.createElement("div");
    div.className = `mb-2 p-2 rounded ${role === "USER" ? "bg-white border" : "bg-white border-start border-4"}`;
    if (role !== "USER") div.style.borderLeftColor = "#0d9488";
    div.innerHTML = `
      <div class="small fw-bold">${escapeHtml(role)} ${isMock ? '<span class="badge bg-warning text-dark ms-1">Mock AI</span>' : ""}</div>
      <div class="small" style="white-space:pre-wrap;">${escapeHtml(text)}</div>
    `;
    box.appendChild(div);
    box.scrollTop = box.scrollHeight;
    lastResponseText = text;
    document.getElementById("ai-copy-btn")?.classList.remove("d-none");
    document.getElementById("ai-retry-btn")?.classList.remove("d-none");
  }

  async function handleSend() {
    const input = document.getElementById("ai-prompt-input");
    const alertEl = document.getElementById("ai-alert");
    const prompt = input?.value?.trim();
    if (!prompt) return;

    alertEl?.classList.add("d-none");
    lastPrompt = prompt;
    const mode = document.getElementById("ai-mode-select")?.value;
    appendMessage("USER", prompt, false);
    input.value = "";

    try {
      if (mode === "WORKFLOW_GENERATE") {
        const res = await window.FlowApi.aiGenerateWorkflow(prompt);
        const d = res?.data;
        currentDraft = d.workflow;
        renderDraftPreview(d.workflow, d.validation, d.notice, []);
        appendMessage("ASSISTANT", `Generated workflow draft "${d.workflow.name}" (${d.workflow.steps?.length || 0} steps, ${d.workflow.form?.fields?.length || 0} form fields). Review below before saving.`, d.mockMode);
      } else if (mode === "WORKFLOW_EXPLAIN") {
        const wfId = document.getElementById("ai-wf-select")?.value;
        const res = await window.FlowApi.aiExplainWorkflow({ workflowId: wfId || null, draft: wfId ? null : currentDraft, question: prompt });
        appendMessage("ASSISTANT", res?.data?.explanation || "No explanation returned.", res?.data?.mockMode);
      } else if (mode === "ANALYTICS_INSIGHTS") {
        const res = await window.FlowApi.aiAnalyticsInsights({ question: prompt });
        const d = res?.data;
        const formatted = `${d.executiveSummary}\n\nFindings:\n- ${(d.findings || []).join("\n- ")}\n\nRecommendations:\n- ${(d.recommendations || []).join("\n- ")}`;
        appendMessage("ASSISTANT", formatted, d.mockMode);
      } else {
        const res = await window.FlowApi.aiChat({ conversationId: activeConversationId, mode: "CHAT", message: prompt });
        activeConversationId = res?.data?.conversationId;
        appendMessage("ASSISTANT", res?.data?.assistantMessage?.content || "", res?.data?.mockMode);
        loadConversations();
      }
      loadAdminUsage();
    } catch (err) {
      if (alertEl) {
        alertEl.textContent = err.message || "AI request failed.";
        alertEl.classList.remove("d-none");
      }
    }
  }

  function renderDraftPreview(wf, validation, notice, changesSummary) {
    const card = document.getElementById("ai-draft-preview-card");
    card?.classList.remove("d-none");
    document.getElementById("ai-draft-name").value = wf.name || "";
    document.getElementById("ai-draft-category").value = wf.category || "GENERAL";
    document.getElementById("ai-draft-sla").value = wf.slaConfig?.targetHours || 48;
    document.getElementById("ai-draft-desc").value = wf.description || "";
    document.getElementById("ai-draft-notice").textContent = notice || "";

    const { escapeHtml } = window.FlowUI;
    document.getElementById("ai-draft-steps").innerHTML = (wf.steps || []).map((s) =>
      `<li class="list-group-item px-0 py-1"><strong>${escapeHtml(s.name)}</strong> <span class="badge bg-light text-dark border">${escapeHtml(s.stepType)}</span> ${s.assigneeRole ? `(${escapeHtml(s.assigneeRole)})` : ""}</li>`
    ).join("");
    document.getElementById("ai-draft-fields").innerHTML = (wf.form?.fields || []).map((f) =>
      `<li class="list-group-item px-0 py-1"><strong>${escapeHtml(f.label)}</strong> <span class="badge bg-light text-dark border">${escapeHtml(f.fieldType)}</span> ${f.required ? '<span class="text-danger">*</span>' : ""}</li>`
    ).join("");

    const valEl = document.getElementById("ai-draft-validation");
    if (valEl && validation) {
      valEl.innerHTML = validation.valid
        ? `<span class="badge bg-success">Schema Valid</span> Ready to save as Draft.`
        : `<span class="badge bg-danger">Validation Issues</span> ${(validation.errors || []).map((e) => escapeHtml(e.message)).join("; ")}`;
    }
    const chEl = document.getElementById("ai-modify-changes");
    if (chEl) {
      chEl.textContent = changesSummary?.length ? `Applied changes: ${changesSummary.join(" ")}` : "";
    }
  }

  async function handleModifyDraft() {
    if (!currentDraft) return;
    const instruction = document.getElementById("ai-modify-input")?.value?.trim();
    if (!instruction) return;
    try {
      const res = await window.FlowApi.aiModifyWorkflow(currentDraft, instruction);
      const d = res?.data;
      currentDraft = d.modifiedWorkflow;
      renderDraftPreview(d.modifiedWorkflow, d.validation, d.notice, d.changesSummary || []);
      document.getElementById("ai-modify-input").value = "";
      window.FlowUI.toast("Draft updated for preview.", "success");
    } catch (err) {
      window.FlowUI.toast(err.message || "Failed to modify draft.", "danger");
    }
  }

  async function handleAcceptDraft() {
    if (!currentDraft) return;
    currentDraft.name = document.getElementById("ai-draft-name").value.trim() || currentDraft.name;
    currentDraft.category = document.getElementById("ai-draft-category").value.trim() || currentDraft.category;
    currentDraft.description = document.getElementById("ai-draft-desc").value.trim();
    const slaHrs = Number(document.getElementById("ai-draft-sla").value || 48);
    currentDraft.slaConfig = { ...(currentDraft.slaConfig || {}), targetHours: slaHrs, warningHours: 12, escalationEnabled: true };

    try {
      const created = await window.FlowApi.createWorkflow(currentDraft);
      window.FlowUI.toast("Saved as DRAFT! Opening in Workflow Builder for review and manual publishing.", "success");
      window.location.href = `workflow-builder.html?id=${encodeURIComponent(created.data.id)}`;
    } catch (err) {
      window.FlowUI.toast(err.message || "Could not save draft workflow.", "danger");
    }
  }

  async function loadAdminUsage() {
    const user = window.FlowAuth?.getUser();
    if (!(user?.roles || []).includes("ADMIN")) return;
    const card = document.getElementById("ai-usage-card");
    if (!card) return;
    card.classList.remove("d-none");
    try {
      const res = await window.FlowApi.getAiUsageAnalytics();
      const u = res?.data || {};
      document.getElementById("ai-usage-total").textContent = String(u.totalRequests ?? 0);
      document.getElementById("ai-usage-failed").textContent = String(u.failedRequests ?? 0);
      document.getElementById("ai-usage-tokens").textContent = String(u.totalTokens ?? 0);
      document.getElementById("ai-usage-cost-notice").textContent = u.costNotice || "";
    } catch {
      // Ignore
    }
  }
})();
