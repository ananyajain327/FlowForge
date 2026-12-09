/**
 * FlowForge Reusable Dynamic Form Renderer (Phase 5+)
 * Renders structured workflow form schemas safely for both Phase 5 Builder Previews
 * and Phase 7 Request Submissions.
 */
window.FlowFormRenderer = (() => {
  function renderForm(containerEl, formDef, options = {}) {
    if (!containerEl) return;
    const { escapeHtml, renderEmptyState } = window.FlowUI;
    const previewMode = Boolean(options.previewMode);
    const fields = [...(formDef?.fields || [])].sort(
      (a, b) => (a.displayOrder ?? 0) - (b.displayOrder ?? 0)
    );

    if (fields.length === 0) {
      containerEl.innerHTML = renderEmptyState({
        title: "No form fields configured",
        description: "Add fields in the Dynamic Form Builder to preview what requesters will submit."
      });
      return;
    }

    const fieldsHtml = fields
      .map((field, idx) => {
        const inputId = `ff-dyn-${escapeHtml(field.fieldKey)}-${idx}`;
        const reqStar = field.required ? '<span class="text-danger ms-1">*</span>' : "";
        const descHtml = field.description
          ? `<div class="small text-muted mb-1">${escapeHtml(field.description)}</div>`
          : "";
        const val = field.defaultValue ?? "";
        const requiredAttr = field.required ? "required" : "";
        const v = field.validation || {};

        let controlHtml = "";
        switch (field.fieldType) {
          case "TEXTAREA":
            controlHtml = `<textarea id="${inputId}" name="${escapeHtml(field.fieldKey)}" class="form-control ff-form-control" rows="3" placeholder="${escapeHtml(field.placeholder || "")}" ${v.minLength ? `minlength="${Number(v.minLength)}"` : ""} ${v.maxLength ? `maxlength="${Number(v.maxLength)}"` : ""} ${requiredAttr}>${escapeHtml(val)}</textarea>`;
            break;

          case "NUMBER":
            controlHtml = `<input type="number" step="any" id="${inputId}" name="${escapeHtml(field.fieldKey)}" class="form-control ff-form-control" value="${escapeHtml(val)}" placeholder="${escapeHtml(field.placeholder || "")}" ${v.minValue !== null && v.minValue !== undefined ? `min="${Number(v.minValue)}"` : ""} ${v.maxValue !== null && v.maxValue !== undefined ? `max="${Number(v.maxValue)}"` : ""} ${requiredAttr}>`;
            break;

          case "EMAIL":
            controlHtml = `<input type="email" id="${inputId}" name="${escapeHtml(field.fieldKey)}" class="form-control ff-form-control" value="${escapeHtml(val)}" placeholder="${escapeHtml(field.placeholder || "name@organization.edu")}" ${requiredAttr}>`;
            break;

          case "DATE":
            controlHtml = `<input type="date" id="${inputId}" name="${escapeHtml(field.fieldKey)}" class="form-control ff-form-control" value="${escapeHtml(val)}" ${requiredAttr}>`;
            break;

          case "SELECT": {
            const opts = (field.options || [])
              .map(
                (opt) =>
                  `<option value="${escapeHtml(opt)}" ${opt === val ? "selected" : ""}>${escapeHtml(opt)}</option>`
              )
              .join("");
            controlHtml = `<select id="${inputId}" name="${escapeHtml(field.fieldKey)}" class="form-select ff-form-select" ${requiredAttr}><option value="">Select an option...</option>${opts}</select>`;
            break;
          }

          case "RADIO": {
            const opts = (field.options || [])
              .map(
                (opt, optIdx) => `
                <div class="form-check">
                  <input class="form-check-input" type="radio" name="${escapeHtml(field.fieldKey)}" id="${inputId}-${optIdx}" value="${escapeHtml(opt)}" ${opt === val ? "checked" : ""} ${requiredAttr}>
                  <label class="form-check-label small" for="${inputId}-${optIdx}">${escapeHtml(opt)}</label>
                </div>
              `
              )
              .join("");
            controlHtml = `<div class="d-flex flex-column gap-1 pt-1">${opts || '<span class="small text-muted">No options configured</span>'}</div>`;
            break;
          }

          case "CHECKBOX":
            controlHtml = `
              <div class="form-check pt-1">
                <input class="form-check-input" type="checkbox" id="${inputId}" name="${escapeHtml(field.fieldKey)}" ${val === "true" ? "checked" : ""} ${requiredAttr}>
                <label class="form-check-label small text-secondary" for="${inputId}">${escapeHtml(field.placeholder || field.label)}</label>
              </div>
            `;
            break;

          case "FILE":
            controlHtml = `
              <input type="file" id="${inputId}" name="${escapeHtml(field.fieldKey)}" class="form-control ff-form-control" accept=".pdf,.png,.jpg,.jpeg,.webp,.txt,.csv,.doc,.docx,.xls,.xlsx,.ppt,.pptx">
              <div class="small text-muted mt-1">Select a reference file here, or upload full documents in <strong>Document Attachments</strong> on the Request Detail page after creating the request.</div>
            `;
            break;

          default:
            controlHtml = `<input type="text" id="${inputId}" name="${escapeHtml(field.fieldKey)}" class="form-control ff-form-control" value="${escapeHtml(val)}" placeholder="${escapeHtml(field.placeholder || "")}" ${v.minLength ? `minlength="${Number(v.minLength)}"` : ""} ${v.maxLength ? `maxlength="${Number(v.maxLength)}"` : ""} ${requiredAttr}>`;
            break;
        }

        return `
          <div class="mb-3">
            <label for="${inputId}" class="ff-form-label">${escapeHtml(field.label)}${reqStar}</label>
            ${descHtml}
            ${controlHtml}
          </div>
        `;
      })
      .join("");

    containerEl.innerHTML = `
      <div class="border rounded p-3 bg-light">
        <div class="mb-3 pb-2 border-bottom">
          <h6 class="fw-bold mb-1">${escapeHtml(formDef?.title || "Request Details")}</h6>
          ${formDef?.description ? `<div class="small text-secondary">${escapeHtml(formDef.description)}</div>` : ""}
        </div>
        <form class="ff-dynamic-rendered-form" novalidate>
          ${fieldsHtml}
          ${
            previewMode
              ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm" id="ff-test-form-preview-btn">Test Form Validation</button>`
              : ""
          }
        </form>
      </div>
    `;

    if (previewMode) {
      const formEl = containerEl.querySelector(".ff-dynamic-rendered-form");
      containerEl.querySelector("#ff-test-form-preview-btn")?.addEventListener("click", () => {
        formEl.classList.add("was-validated");
        if (formEl.checkValidity()) {
          window.FlowUI.toast("Form inputs passed preview validation.", "success");
        } else {
          window.FlowUI.toast("Please fill required fields to test validation.", "warning");
        }
      });
    }
  }

  return { renderForm };
})();
