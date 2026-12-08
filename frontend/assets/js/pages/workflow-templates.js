/**
 * FlowForge Workflow Templates Gallery (Phase 5)
 */
document.addEventListener("DOMContentLoaded", () => {
  window.FlowShell.init({
    activeId: "workflow-templates",
    pageTitle: "Workflow Templates"
  });

  const { escapeHtml, renderEmptyState } = window.FlowUI;
  let isAdmin = false;

  function showAlert(message) {
    const el = document.getElementById("ff-tpl-alert");
    if (!el) return;
    if (!message) {
      el.classList.add("d-none");
      el.textContent = "";
      return;
    }
    el.textContent = message;
    el.classList.remove("d-none");
  }

  function openTemplatePreviewModal(tpl) {
    const steps = tpl.definition?.steps || [];
    const transitions = tpl.definition?.transitions || [];

    const stepsHtml = steps
      .map((s) => {
        const outgoing = transitions
          .filter((t) => t.fromStepKey === s.stepKey)
          .map((t) => `${t.label || "Next"} → ${t.toStepKey}`)
          .join(" | ");
        return `
        <div class="border rounded p-2 mb-2 bg-light">
          <div class="d-flex justify-content-between align-items-center">
            <span class="fw-semibold small">${escapeHtml(s.name)}</span>
            <span class="ff-badge ff-badge-blue">${escapeHtml(s.stepType)}</span>
          </div>
          ${s.description ? `<div class="text-secondary" style="font-size: 0.78rem;">${escapeHtml(s.description)}</div>` : ""}
          ${outgoing ? `<div class="text-muted mt-1" style="font-size: 0.74rem;">Routes: ${escapeHtml(outgoing)}</div>` : ""}
        </div>
      `;
      })
      .join("");

    window.FlowUI.openModal({
      title: `${tpl.name} — Template Preview`,
      bodyHtml: `
        <p class="small text-secondary mb-3">${escapeHtml(tpl.description)}</p>
        <h6 class="fw-bold small text-uppercase text-muted mb-2">Workflow Steps (${steps.length})</h6>
        <div class="mb-3">${stepsHtml}</div>
        <h6 class="fw-bold small text-uppercase text-muted mb-2">Dynamic Request Form (${tpl.formFieldCount} fields)</h6>
        <div id="ff-tpl-form-preview"></div>
      `,
      confirmLabel: isAdmin ? "Create Draft from Template" : "",
      onConfirm: async (modal) => {
        try {
          const res = await window.FlowApi.createWorkflowFromTemplate(tpl.id);
          modal.hide();
          window.FlowUI.toast("Draft workflow created from template.", "success");
          window.location.href = `workflow-builder.html?id=${encodeURIComponent(res.data.id)}`;
        } catch (err) {
          window.FlowUI.toast(err.message || "Could not create workflow from template.", "danger");
        }
      }
    });

    const previewHost = document.getElementById("ff-tpl-form-preview");
    if (previewHost && window.FlowFormRenderer) {
      window.FlowFormRenderer.renderForm(previewHost, tpl.definition?.form, { previewMode: true });
    }
  }

  function renderTemplates(templates) {
    const grid = document.getElementById("ff-tpl-grid");
    if (!grid) return;

    if (!templates || templates.length === 0) {
      grid.innerHTML = `<div class="col-12">${renderEmptyState({
        title: "No workflow templates found",
        description: "Predefined workflow templates could not be loaded."
      })}</div>`;
      return;
    }

    grid.innerHTML = templates
      .map(
        (tpl) => `
      <div class="col-md-6 col-xl-4">
        <div class="ff-card h-100 d-flex flex-column justify-content-between p-4">
          <div>
            <div class="d-flex justify-content-between align-items-center mb-2">
              <div class="d-flex flex-wrap gap-1 align-items-center">
                <span class="ff-badge ff-badge-teal">${escapeHtml(tpl.category)}</span>
                ${tpl.publicTemplate === false ? '<span class="ff-badge ff-badge-warning">Org Private</span>' : ""}
              </div>
              <span class="small text-muted">${escapeHtml(tpl.stepCount)} steps • ${escapeHtml(tpl.formFieldCount)} fields</span>
            </div>
            <h5 class="fw-bold mb-2">${escapeHtml(tpl.name)}</h5>
            <p class="small text-secondary mb-2">${escapeHtml(tpl.description)}</p>
            ${
              (tpl.tags || []).length
                ? `<div class="d-flex flex-wrap gap-1 mb-3">${tpl.tags.map((tg) => `<span class="badge bg-light text-secondary border">#${escapeHtml(tg)}</span>`).join("")}</div>`
                : `<div class="mb-3"></div>`
            }
          </div>
          <div class="d-flex flex-wrap gap-2 pt-3 border-top">
            <button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-tpl-preview" data-id="${escapeHtml(tpl.id)}">Preview</button>
            ${
              isAdmin
                ? `<button type="button" class="ff-btn ff-btn-primary ff-btn-sm ff-tpl-use" data-id="${escapeHtml(tpl.id)}">Use Template</button>`
                : ""
            }
            ${
              isAdmin && tpl.publicTemplate === false
                ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm text-danger ff-tpl-del" data-id="${escapeHtml(tpl.id)}">Delete</button>`
                : ""
            }
          </div>
        </div>
      </div>
    `
      )
      .join("");

    grid.querySelectorAll(".ff-tpl-preview").forEach((btn) => {
      btn.addEventListener("click", () => {
        const tpl = templates.find((t) => t.id === btn.dataset.id);
        if (tpl) openTemplatePreviewModal(tpl);
      });
    });

    grid.querySelectorAll(".ff-tpl-use").forEach((btn) => {
      btn.addEventListener("click", async () => {
        window.FlowUI.setButtonLoading(btn, true, "Creating...");
        try {
          const res = await window.FlowApi.createWorkflowFromTemplate(btn.dataset.id);
          window.FlowUI.toast("Draft created! Opening Workflow Builder...", "success");
          window.location.href = `workflow-builder.html?id=${encodeURIComponent(res.data.id)}`;
        } catch (err) {
          window.FlowUI.toast(err.message || "Could not create workflow from template.", "danger");
          window.FlowUI.setButtonLoading(btn, false);
        }
      });
    });
    grid.querySelectorAll(".ff-tpl-del").forEach((btn) => {
      btn.addEventListener("click", () => {
        window.FlowUI.confirmAction({
          title: "Delete Organization Template?",
          message: "This removes the private template from your organization marketplace.",
          confirmLabel: "Delete",
          confirmClass: "ff-btn-danger",
          onConfirm: async (modal) => {
            modal.hide();
            try {
              await window.FlowApi.deleteWorkflowTemplate(btn.dataset.id);
              window.FlowUI.toast("Template deleted.", "success");
              await loadTemplates();
            } catch (err) {
              window.FlowUI.toast(err.message || "Could not delete template.", "danger");
            }
          }
        });
      });
    });
  }

  async function loadTemplates() {
    showAlert("");
    const params = {
      search: (document.getElementById("ff-tpl-search")?.value || "").trim(),
      category: document.getElementById("ff-tpl-category")?.value || "",
      tag: (document.getElementById("ff-tpl-tag")?.value || "").trim(),
      orgOnly: document.getElementById("ff-tpl-org-only")?.checked ? "true" : "false"
    };
    const res = await window.FlowApi.listWorkflowTemplates(params);
    renderTemplates(res.data || []);
  }

  async function initPage() {
    showAlert("");
    try {
      const meRes = await window.FlowApi.getCurrentUser();
      window.FlowAuth.setUser(meRes.data);
      isAdmin = Boolean(meRes.data?.roles?.includes("ADMIN"));
      await loadTemplates();

      document.getElementById("ff-tpl-filter-btn")?.addEventListener("click", () => loadTemplates());
      document.getElementById("ff-tpl-category")?.addEventListener("change", () => loadTemplates());
      document.getElementById("ff-tpl-org-only")?.addEventListener("change", () => loadTemplates());
      document.getElementById("ff-tpl-search")?.addEventListener("keydown", (e) => {
        if (e.key === "Enter") loadTemplates();
      });
    } catch (err) {
      showAlert(err.message || "Failed to load workflow templates.");
    }
  }

  initPage();
});
