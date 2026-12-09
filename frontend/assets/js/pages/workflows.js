/**
 * FlowForge Workflows Dashboard & Directory Page (Phase 5)
 */
document.addEventListener("DOMContentLoaded", () => {
  let state = {
    search: "",
    category: "",
    status: "",
    page: 0,
    size: 10
  };

  let isAdmin = false;
  let isManager = false;
  let searchDebounce = null;

  window.FlowShell.init({
    activeId: "workflows",
    pageTitle: "Workflows",
    onSearch: (val) => {
      const localInput = document.getElementById("ff-wf-search");
      if (localInput) localInput.value = val;
      scheduleSearch(val);
    }
  });

  const { escapeHtml, statusBadge, renderEmptyState, renderPagination, formatDate } = window.FlowUI;

  function showAlert(message) {
    const el = document.getElementById("ff-wf-alert");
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
      loadWorkflows();
    }, 250);
  }

  function renderLoading() {
    const tbody = document.getElementById("ff-wf-tbody");
    const emptyEl = document.getElementById("ff-wf-empty");
    const wrapEl = document.getElementById("ff-wf-table-wrap");
    if (!tbody) return;
    emptyEl?.classList.add("d-none");
    wrapEl?.classList.remove("d-none");
    tbody.innerHTML = Array.from({ length: 4 })
      .map(
        () => `
      <tr>
        <td><div class="ff-skeleton" style="height: 16px; width: 170px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 90px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 70px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 100px;"></div></td>
        <td><div class="ff-skeleton" style="height: 22px; width: 80px; border-radius: 999px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 110px;"></div></td>
        <td><div class="ff-skeleton" style="height: 28px; width: 150px;"></div></td>
      </tr>
    `
      )
      .join("");
  }

  function openCreateWorkflowModal() {
    window.FlowUI.openModal({
      title: "Create New Workflow",
      bodyHtml: `
        <form id="ff-create-wf-form" novalidate>
          <div class="mb-3">
            <label for="wf-new-name" class="ff-form-label">Workflow Name</label>
            <input type="text" id="wf-new-name" class="form-control ff-form-control" placeholder="e.g. Lab Equipment Approval" required minlength="2" maxlength="150">
            <div class="invalid-feedback">Workflow name must be 2–150 characters.</div>
          </div>
          <div class="mb-3">
            <label for="wf-new-category" class="ff-form-label">Category</label>
            <input type="text" id="wf-new-category" class="form-control ff-form-control" placeholder="e.g. Procurement, HR, Finance, IT" required maxlength="80">
            <div class="invalid-feedback">Category is required.</div>
          </div>
          <div class="mb-0">
            <label for="wf-new-desc" class="ff-form-label">Description (Optional)</label>
            <textarea id="wf-new-desc" class="form-control ff-form-control" rows="2" maxlength="1000" placeholder="Describe when and how this workflow is used"></textarea>
          </div>
        </form>
      `,
      confirmLabel: "Create & Open Builder",
      onConfirm: async (modal) => {
        const form = document.getElementById("ff-create-wf-form");
        form.classList.add("was-validated");
        if (!form.checkValidity()) return;

        try {
          const res = await window.FlowApi.createWorkflow({
            name: document.getElementById("wf-new-name").value.trim(),
            category: document.getElementById("wf-new-category").value.trim(),
            description: document.getElementById("wf-new-desc").value.trim() || null
          });
          modal.hide();
          window.FlowUI.toast("Draft workflow created.", "success");
          window.location.href = `workflow-builder.html?id=${encodeURIComponent(res.data.id)}`;
        } catch (err) {
          window.FlowUI.toast(err.message || "Could not create workflow.", "danger");
        }
      }
    });
  }

  function collectDynamicFormValues(containerEl, formDef) {
    const formData = {};
    const selectedFiles = [];
    const fields = formDef?.fields || [];
    for (const field of fields) {
      const key = field.fieldKey;
      if (field.fieldType === "CHECKBOX") {
        const input = containerEl.querySelector(`input[name="${CSS.escape(key)}"]`);
        formData[key] = input ? Boolean(input.checked) : false;
      } else if (field.fieldType === "RADIO") {
        const checked = containerEl.querySelector(`input[name="${CSS.escape(key)}"]:checked`);
        formData[key] = checked ? checked.value : null;
      } else if (field.fieldType === "FILE") {
        const input = containerEl.querySelector(`input[name="${CSS.escape(key)}"]`);
        const file = input?.files?.[0] || null;
        formData[key] = file ? file.name : null;
        if (file) {
          selectedFiles.push(file);
        }
      } else {
        const input = containerEl.querySelector(`[name="${CSS.escape(key)}"]`);
        const raw = input ? input.value : "";
        formData[key] = raw === "" ? null : raw;
      }
    }
    return { formData, selectedFiles };
  }

  async function openStartWorkflowModal(workflowId, workflowName) {
    try {
      const res = await window.FlowApi.getWorkflow(workflowId);
      const wf = res.data;
      const formDef = wf.activeVersion?.form || null;

      window.FlowUI.openModal({
        title: `New Request: ${workflowName || wf.name}`,
        bodyHtml: `
          <div class="mb-3">
            <label for="ff-req-title" class="ff-form-label">Request Title <span class="text-danger">*</span></label>
            <input type="text" id="ff-req-title" class="form-control ff-form-control" value="${escapeHtml(wf.name)}" maxlength="200" required>
          </div>
          <div class="mb-3">
            <label for="ff-req-desc" class="ff-form-label">Description (Optional)</label>
            <textarea id="ff-req-desc" class="form-control ff-form-control" rows="2" maxlength="1000" placeholder="Add context for approvers"></textarea>
          </div>
          <div class="form-check mb-3">
            <input class="form-check-input" type="checkbox" id="ff-req-save-draft">
            <label class="form-check-label small" for="ff-req-save-draft">Save as Draft (do not submit yet)</label>
          </div>
          <div id="ff-start-wf-form-host">
            <div class="text-muted small">Loading request form...</div>
          </div>
        `,
        confirmLabel: "Submit Request",
        onConfirm: async (modal) => {
          const title = document.getElementById("ff-req-title")?.value.trim();
          const description = document.getElementById("ff-req-desc")?.value.trim() || null;
          const saveAsDraft = Boolean(document.getElementById("ff-req-save-draft")?.checked);
          if (!title) {
            window.FlowUI.toast("Request title is required.", "warning");
            return;
          }

          const host = document.getElementById("ff-start-wf-form-host");
          const dynForm = host?.querySelector(".ff-dynamic-rendered-form");
          if (!saveAsDraft && dynForm) {
            dynForm.classList.add("was-validated");
            if (!dynForm.checkValidity()) {
              window.FlowUI.toast("Please fill in all required fields.", "warning");
              return;
            }
          }
          const { formData, selectedFiles } = collectDynamicFormValues(host, formDef);
          const idempotencyKey = typeof crypto !== "undefined" && crypto.randomUUID
            ? crypto.randomUUID()
            : `ff-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;

          try {
            const created = await window.FlowApi.createRequest({
              workflowId: wf.id,
              title,
              description,
              formData,
              saveAsDraft,
              idempotencyKey: saveAsDraft ? null : idempotencyKey
            });
            for (const file of selectedFiles) {
              await window.FlowApi.uploadRequestAttachment(created.data.id, file);
            }
            modal.hide();
            window.FlowUI.toast(
              saveAsDraft ? "Request draft saved." : "Request submitted.",
              "success"
            );
            window.location.href = `request-detail.html?requestId=${encodeURIComponent(created.data.id)}`;
          } catch (err) {
            window.FlowUI.toast(err.message || "Failed to create request.", "danger");
          }
        }
      });

      const host = document.getElementById("ff-start-wf-form-host");
      if (formDef && formDef.fields && formDef.fields.length > 0 && window.FlowFormRenderer) {
        window.FlowFormRenderer.renderForm(host, formDef, { previewMode: false });
      } else {
        host.innerHTML = `<p class="text-secondary small mb-0">This workflow has no input form fields. Click <strong>Submit Request</strong> to start it immediately.</p>`;
      }
    } catch (err) {
      window.FlowUI.toast(err.message || "Could not load workflow form.", "danger");
    }
  }

  async function loadDashboard() {
    if (!isAdmin && !isManager) return;
    document.getElementById("ff-wf-dashboard")?.classList.remove("d-none");
    document.getElementById("ff-wf-recent-col")?.classList.remove("d-none");
    try {
      const res = await window.FlowApi.getWorkflowDashboard();
      const d = res.data;
      document.getElementById("ff-wf-kpi-total").textContent = d.totalWorkflows;
      document.getElementById("ff-wf-kpi-published").textContent = d.publishedWorkflows;
      document.getElementById("ff-wf-kpi-draft").textContent = d.draftWorkflows;
      document.getElementById("ff-wf-kpi-archived").textContent = d.archivedWorkflows;

      const catSelect = document.getElementById("ff-wf-category");
      if (catSelect) {
        const currentVal = state.category;
        catSelect.innerHTML = [
          '<option value="">All Categories</option>',
          ...(d.categories || []).map(
            (cat) => `<option value="${escapeHtml(cat)}" ${cat === currentVal ? "selected" : ""}>${escapeHtml(cat)}</option>`
          )
        ].join("");
      }

      const recentHost = document.getElementById("ff-wf-recent-list");
      if (recentHost) {
        const recent = d.recentlyUpdated || [];
        if (recent.length === 0) {
          recentHost.innerHTML = `<div class="small text-muted">No workflows created yet.</div>`;
        } else {
          recentHost.innerHTML = recent
            .map(
              (wf) => `
            <a href="workflow-builder.html?id=${encodeURIComponent(wf.id)}" class="d-block p-2 mb-2 rounded border text-decoration-none bg-light">
              <div class="d-flex justify-content-between align-items-center gap-1">
                <span class="fw-semibold small text-dark text-truncate">${escapeHtml(wf.name)}</span>
                ${statusBadge(wf.status)}
              </div>
              <div class="text-muted mt-1" style="font-size: 0.74rem;">v${escapeHtml(wf.currentVersionNumber)} • ${escapeHtml(formatDate(wf.updatedAt))}</div>
            </a>
          `
            )
            .join("");
        }
      }
    } catch {
      // Dashboard KPI error does not block workflow list
    }
  }

  function renderWorkflows(pageData) {
    const tbody = document.getElementById("ff-wf-tbody");
    const emptyEl = document.getElementById("ff-wf-empty");
    const wrapEl = document.getElementById("ff-wf-table-wrap");
    const pagEl = document.getElementById("ff-wf-pagination");
    if (!tbody || !emptyEl || !wrapEl) return;

    const items = pageData?.items || [];
    if (items.length === 0) {
      wrapEl.classList.add("d-none");
      emptyEl.classList.remove("d-none");
      emptyEl.innerHTML = renderEmptyState({
        title: "No workflows found",
        description:
          state.search || state.category || state.status
            ? "No workflows match your active filters."
            : isAdmin
              ? "Create a workflow from scratch or start quickly with one of our 6 built-in templates."
              : "No published workflows are available in your organization yet.",
        actionHtml: isAdmin
          ? `<div class="d-flex flex-wrap justify-content-center gap-2">
               <button type="button" class="ff-btn ff-btn-primary ff-btn-sm" id="ff-empty-new-wf">+ Create Workflow</button>
               <a href="workflow-templates.html" class="ff-btn ff-btn-outline ff-btn-sm">Browse Templates</a>
             </div>`
          : ""
      });
      document.getElementById("ff-empty-new-wf")?.addEventListener("click", openCreateWorkflowModal);
      if (pagEl) pagEl.innerHTML = "";
      return;
    }

    emptyEl.classList.add("d-none");
    wrapEl.classList.remove("d-none");

    tbody.innerHTML = items
      .map((wf) => {
        const versionText = wf.publishedVersionNumber
          ? `v${wf.currentVersionNumber} (Pub v${wf.publishedVersionNumber})`
          : `v${wf.currentVersionNumber}`;
        const archiveBtn =
          wf.status !== "ARCHIVED"
            ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm text-danger ff-wf-archive" data-id="${escapeHtml(wf.id)}" data-name="${escapeHtml(wf.name)}">Archive</button>`
            : `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-wf-restore" data-id="${escapeHtml(wf.id)}" data-target="${wf.publishedVersionNumber ? "PUBLISHED" : "DRAFT"}">Restore</button>`;

        return `
        <tr>
          <td>
            <div class="fw-semibold">${escapeHtml(wf.name)}</div>
            <div class="text-muted small">${escapeHtml(wf.code)}</div>
          </td>
          <td><span class="ff-badge ff-badge-blue">${escapeHtml(wf.category)}</span></td>
          <td class="small text-nowrap">${escapeHtml(versionText)}</td>
          <td class="small text-secondary text-nowrap">${escapeHtml(wf.stepCount)} steps • ${escapeHtml(wf.formFieldCount)} fields</td>
          <td>${statusBadge(wf.status)}</td>
          <td class="small text-secondary text-nowrap">${escapeHtml(formatDate(wf.updatedAt))}</td>
          <td>
            <div class="d-flex flex-wrap gap-1">
              ${
                wf.status === "PUBLISHED"
                  ? `<button type="button" class="ff-btn ff-btn-primary ff-btn-sm ff-wf-start" data-id="${escapeHtml(wf.id)}" data-name="${escapeHtml(wf.name)}">Start Request</button>`
                  : ""
              }
              <a href="workflow-builder.html?id=${encodeURIComponent(wf.id)}" class="ff-btn ff-btn-outline ff-btn-sm">${isAdmin ? "Configure" : "Inspect"}</a>
              ${
                isAdmin
                  ? `
                <button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-wf-duplicate" data-id="${escapeHtml(wf.id)}">Duplicate</button>
                ${
                  wf.status !== "ARCHIVED"
                    ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-wf-publish" data-id="${escapeHtml(wf.id)}" data-name="${escapeHtml(wf.name)}">Publish</button>`
                    : ""
                }
                ${archiveBtn}
              `
                  : ""
              }
            </div>
          </td>
        </tr>
      `;
      })
      .join("");

    tbody.querySelectorAll(".ff-wf-start").forEach((btn) => {
      btn.addEventListener("click", () => openStartWorkflowModal(btn.dataset.id, btn.dataset.name));
    });

    tbody.querySelectorAll(".ff-wf-duplicate").forEach((btn) => {
      btn.addEventListener("click", async () => {
        try {
          const res = await window.FlowApi.duplicateWorkflow(btn.dataset.id);
          window.FlowUI.toast(`Duplicated as "${res.data.name}".`, "success");
          await Promise.all([loadDashboard(), loadWorkflows()]);
        } catch (err) {
          window.FlowUI.toast(err.message || "Could not duplicate workflow.", "danger");
        }
      });
    });

    tbody.querySelectorAll(".ff-wf-publish").forEach((btn) => {
      btn.addEventListener("click", () => {
        const wfId = btn.dataset.id;
        const wfName = btn.dataset.name;
        window.FlowUI.confirmAction({
          title: `Publish "${wfName}"?`,
          message:
            "Publishing validates the flow, locks the current draft into an immutable version, and makes it active for future requests.",
          confirmLabel: "Validate & Publish",
          confirmClass: "ff-btn-primary",
          onConfirm: async (modal) => {
            try {
              await window.FlowApi.publishWorkflow(wfId);
              modal.hide();
              window.FlowUI.toast("Workflow published successfully.", "success");
              await Promise.all([loadDashboard(), loadWorkflows()]);
            } catch (err) {
              modal.hide();
              const issues = err.data?.errors || [];
              if (issues.length > 0) {
                window.FlowUI.toast(
                  `Publish blocked: ${issues[0].message} Open in Builder to fix ${issues.length} validation issue(s).`,
                  "danger"
                );
              } else {
                window.FlowUI.toast(err.message || "Publish failed.", "danger");
              }
            }
          }
        });
      });
    });

    tbody.querySelectorAll(".ff-wf-archive").forEach((btn) => {
      btn.addEventListener("click", () => {
        const wfId = btn.dataset.id;
        const wfName = btn.dataset.name;
        window.FlowUI.confirmAction({
          title: `Archive "${wfName}"?`,
          message: "Archived workflows become read-only and cannot be published until restored.",
          confirmLabel: "Archive",
          confirmClass: "ff-btn-danger",
          onConfirm: async (modal) => {
            try {
              await window.FlowApi.updateWorkflowStatus(wfId, "ARCHIVED");
              modal.hide();
              window.FlowUI.toast("Workflow archived.", "success");
              await Promise.all([loadDashboard(), loadWorkflows()]);
            } catch (err) {
              window.FlowUI.toast(err.message || "Could not archive workflow.", "danger");
            }
          }
        });
      });
    });

    tbody.querySelectorAll(".ff-wf-restore").forEach((btn) => {
      btn.addEventListener("click", async () => {
        try {
          await window.FlowApi.updateWorkflowStatus(btn.dataset.id, btn.dataset.target);
          window.FlowUI.toast("Workflow restored.", "success");
          await Promise.all([loadDashboard(), loadWorkflows()]);
        } catch (err) {
          window.FlowUI.toast(err.message || "Could not restore workflow.", "danger");
        }
      });
    });

    renderPagination(pagEl, pageData, (nextPage) => {
      state.page = nextPage;
      loadWorkflows();
    });
  }

  async function loadWorkflows() {
    showAlert("");
    renderLoading();
    try {
      const res = await window.FlowApi.listWorkflows({
        search: state.search,
        category: state.category,
        status: state.status,
        page: state.page,
        size: state.size
      });
      renderWorkflows(res.data);
    } catch (err) {
      showAlert(err.message || "Failed to load workflows.");
    }
  }

  async function initPage() {
    try {
      const meRes = await window.FlowApi.getCurrentUser();
      const me = meRes.data;
      window.FlowAuth.setUser(me);
      isAdmin = Boolean(me?.roles?.includes("ADMIN"));
      isManager = Boolean(me?.roles?.includes("MANAGER"));

      if (isAdmin) {
        document.getElementById("ff-create-wf-btn")?.classList.remove("d-none");
      } else {
        document.getElementById("ff-wf-list-col").className = "col-12";
        if (!isManager) {
          document.getElementById("ff-wf-list-subtitle").textContent =
            "Showing published workflows available in your organization.";
          const statusSelect = document.getElementById("ff-wf-status");
          if (statusSelect) {
            statusSelect.value = "PUBLISHED";
            statusSelect.disabled = true;
          }
        }
      }
    } catch (err) {
      showAlert(err.message || "Could not initialize workflows.");
      return;
    }

    document.getElementById("ff-create-wf-btn")?.addEventListener("click", openCreateWorkflowModal);
    document.getElementById("ff-wf-search")?.addEventListener("input", (e) => scheduleSearch(e.target.value));
    document.getElementById("ff-wf-category")?.addEventListener("change", (e) => {
      state.category = e.target.value;
      state.page = 0;
      loadWorkflows();
    });
    document.getElementById("ff-wf-status")?.addEventListener("change", (e) => {
      state.status = e.target.value;
      state.page = 0;
      loadWorkflows();
    });

    await Promise.all([loadDashboard(), loadWorkflows()]);
  }

  initPage();
});
