/**
 * FlowForge Visual Workflow Builder & Configuration Editor (Phase 5)
 */
document.addEventListener("DOMContentLoaded", () => {
  window.FlowShell.init({
    activeId: "workflows",
    pageTitle: "Workflow Builder"
  });

  const { escapeHtml, statusBadge, renderEmptyState, formatDate } = window.FlowUI;

  const CONDITION_OPERATORS = [
    ["EQUALS", "Equals (=)"],
    ["NOT_EQUALS", "Not Equals (!=)"],
    ["GREATER_THAN", "Greater Than (>)"],
    ["LESS_THAN", "Less Than (<)"],
    ["GREATER_THAN_OR_EQUAL", "Greater or Equal (>=)"],
    ["LESS_THAN_OR_EQUAL", "Less or Equal (<=)"],
    ["CONTAINS", "Contains"],
    ["IS_EMPTY", "Is Empty"],
    ["IS_NOT_EMPTY", "Is Not Empty"]
  ];

  const CONDITION_FIELD_TYPES = ["TEXT", "NUMBER", "BOOLEAN", "DATE", "DROPDOWN"];
  const FORM_FIELD_TYPES = ["TEXT", "TEXTAREA", "NUMBER", "EMAIL", "DATE", "SELECT", "RADIO", "CHECKBOX", "FILE"];

  const params = new URLSearchParams(window.location.search);
  const workflowId = params.get("id");

  let workflow = null;
  let draftState = null; // mutable editing copy of WorkflowRequest
  let selectedStepKey = null;
  let selectedFieldIndex = 0;
  let isAdmin = false;
  let isEditable = false;
  let isDirty = false;
  let orgUsers = [];

  function setDirty(dirty) {
    isDirty = Boolean(dirty && isEditable);
    const badge = document.getElementById("ff-builder-dirty-badge");
    if (badge) {
      badge.classList.toggle("d-none", !isDirty);
    }
  }

  window.addEventListener("beforeunload", (e) => {
    if (isDirty) {
      e.preventDefault();
      e.returnValue = "";
    }
  });

  function showAlert(message) {
    const el = document.getElementById("ff-builder-alert");
    if (!el) return;
    if (!message) {
      el.classList.add("d-none");
      el.textContent = "";
      return;
    }
    el.textContent = message;
    el.classList.remove("d-none");
  }

  function renderValidationPanel(validation) {
    const panel = document.getElementById("ff-validation-panel");
    if (!panel) return;
    if (!validation) {
      panel.classList.add("d-none");
      panel.innerHTML = "";
      return;
    }

    const errors = validation.errors || [];
    const warnings = validation.warnings || [];
    panel.classList.remove("d-none");

    if (validation.valid && warnings.length === 0) {
      panel.innerHTML = `
        <div class="ff-card-body d-flex justify-content-between align-items-center py-2 px-3 bg-light">
          <div class="small fw-semibold text-success">✓ Validation passed: workflow configuration is ready to publish.</div>
          <button type="button" class="btn-close btn-sm" id="ff-close-validation-btn" aria-label="Close"></button>
        </div>
      `;
    } else {
      panel.innerHTML = `
        <div class="ff-card-header py-2">
          <div class="fw-bold small ${validation.valid ? "text-warning" : "text-danger"}">
            ${validation.valid ? `Validation passed with ${warnings.length} warning(s)` : `Validation failed: ${errors.length} error(s)`}
          </div>
          <button type="button" class="btn-close btn-sm" id="ff-close-validation-btn" aria-label="Close"></button>
        </div>
        <div class="ff-card-body py-2">
          ${errors
            .map(
              (err) => `
            <div class="small text-danger mb-1">
              • ${err.stepKey ? `<strong>[${escapeHtml(err.stepKey)}]</strong> ` : ""}${err.fieldKey ? `<strong>(${escapeHtml(err.fieldKey)})</strong> ` : ""}${escapeHtml(err.message)}
            </div>
          `
            )
            .join("")}
          ${warnings
            .map(
              (w) => `
            <div class="small text-warning mb-1">
              • Warning: ${escapeHtml(w.message)}
            </div>
          `
            )
            .join("")}
        </div>
      `;
    }

    document.getElementById("ff-close-validation-btn")?.addEventListener("click", () => {
      panel.classList.add("d-none");
    });
  }

  function updateHeader() {
    if (!workflow || !draftState) return;
    document.getElementById("ff-builder-title").textContent = draftState.name || workflow.name;
    document.getElementById("ff-builder-status-badge").innerHTML = statusBadge(workflow.status);

    const ver = workflow.activeVersion;
    const verLabel = `v${ver.versionNumber} (${ver.status})${
      workflow.publishedVersionNumber ? ` • Published: v${workflow.publishedVersionNumber}` : ""
    }`;
    document.getElementById("ff-builder-version-badge").textContent = verLabel;

    if (!isEditable) {
      document.getElementById("ff-builder-subtitle").textContent =
        workflow.status === "ARCHIVED"
          ? "Archived read-only view. Restore or duplicate this workflow to edit."
          : "Read-only view: only organization ADMIN users can edit or publish workflows.";
    } else if (ver.status === "PUBLISHED") {
      document.getElementById("ff-builder-subtitle").textContent =
        `Viewing immutable published v${ver.versionNumber}. Saving edits will create a new Draft v${ver.versionNumber + 1}.`;
    } else {
      document.getElementById("ff-builder-subtitle").textContent =
        "Configure steps, conditional branches, dynamic form fields, and SLA settings.";
    }
  }

  function stepNameForKey(key) {
    const found = (draftState?.steps || []).find((s) => s.stepKey === key);
    return found ? found.name : key;
  }

  function renderFlowCanvas() {
    const host = document.getElementById("ff-flow-canvas");
    if (!host || !draftState) return;

    const steps = draftState.steps || [];
    const transitions = draftState.transitions || [];

    if (steps.length === 0) {
      host.innerHTML = renderEmptyState({
        title: "No workflow steps yet",
        description: "Add Approval or Condition steps to construct your workflow."
      });
      return;
    }

    host.innerHTML = steps
      .map((step, index) => {
        const isSelected = step.stepKey === selectedStepKey;
        const typeClass =
          step.stepType === "START"
            ? "ff-wf-step-card--start"
            : step.stepType === "CONDITION"
              ? "ff-wf-step-card--condition"
              : step.stepType === "END"
                ? "ff-wf-step-card--end"
                : "";

        let subtitle = step.description || "";
        if (step.stepType === "APPROVAL") {
          const who =
            step.assigneeType === "ROLE"
              ? `Role: ${step.assigneeRole || "Unset"}`
              : step.assigneeType === "USER"
                ? `User: ${step.assigneeUserName || "Unset"}`
                : step.assigneeType === "DEPARTMENT_MANAGER"
                  ? "Department Manager"
                  : "Requester";
          subtitle = `${who} • Policy: ${step.approvalPolicy || "ANY_ONE"}`;
        }

        const outRoutes = transitions.filter((t) => t.fromStepKey === step.stepKey);
        const routeHtml = outRoutes.length
          ? outRoutes
              .map(
                (t) =>
                  `<span class="ff-wf-branch-pill">${escapeHtml(t.label || t.routeType)} → ${escapeHtml(stepNameForKey(t.toStepKey))}</span>`
              )
              .join(" ")
          : step.stepType !== "END"
            ? `<span class="ff-badge ff-badge-danger">No outgoing route</span>`
            : "";

        const canMoveUp = isEditable && index > 0 && step.stepType !== "START" && steps[index - 1].stepType !== "START";
        const canMoveDown =
          isEditable && index < steps.length - 1 && step.stepType !== "END" && steps[index + 1].stepType !== "END";
        const canDelete = isEditable && step.stepType !== "START" && step.stepType !== "END";

        const connectorHtml =
          index < steps.length - 1
            ? `
          <div class="ff-wf-connector">
            <div class="ff-wf-connector-line"></div>
            <div>↓</div>
          </div>
        `
            : "";

        return `
        <div class="ff-wf-step-card ${typeClass} ${isSelected ? "active" : ""}" data-step-key="${escapeHtml(step.stepKey)}" tabindex="0">
          <div class="d-flex justify-content-between align-items-start gap-2 mb-1">
            <div>
              <span class="ff-badge ff-badge-neutral me-1">${escapeHtml(step.stepType)}</span>
              <span class="fw-bold small">${escapeHtml(step.name)}</span>
            </div>
            <div class="d-flex gap-1 ff-step-actions">
              ${canMoveUp ? `<button type="button" class="btn btn-light btn-sm border py-0 px-1 ff-step-up" data-idx="${index}" title="Move up">↑</button>` : ""}
              ${canMoveDown ? `<button type="button" class="btn btn-light btn-sm border py-0 px-1 ff-step-down" data-idx="${index}" title="Move down">↓</button>` : ""}
              ${canDelete ? `<button type="button" class="btn btn-light btn-sm border text-danger py-0 px-1 ff-step-del" data-key="${escapeHtml(step.stepKey)}" title="Delete step">✕</button>` : ""}
            </div>
          </div>
          ${subtitle ? `<div class="small text-secondary mb-1">${escapeHtml(subtitle)}</div>` : ""}
          <div class="d-flex flex-wrap gap-1 mt-1">${routeHtml}</div>
        </div>
        ${connectorHtml}
      `;
      })
      .join("");

    host.querySelectorAll(".ff-wf-step-card").forEach((card) => {
      card.addEventListener("click", () => {
        selectedStepKey = card.dataset.stepKey;
        renderFlowCanvas();
        renderStepInspector();
      });
    });

    host.querySelectorAll(".ff-step-up").forEach((btn) => {
      btn.addEventListener("click", (e) => {
        e.stopPropagation();
        moveStep(Number(btn.dataset.idx), -1);
      });
    });
    host.querySelectorAll(".ff-step-down").forEach((btn) => {
      btn.addEventListener("click", (e) => {
        e.stopPropagation();
        moveStep(Number(btn.dataset.idx), 1);
      });
    });
    host.querySelectorAll(".ff-step-del").forEach((btn) => {
      btn.addEventListener("click", (e) => {
        e.stopPropagation();
        deleteStep(btn.dataset.key);
      });
    });
  }

  function moveStep(index, delta) {
    const steps = draftState.steps;
    const targetIdx = index + delta;
    if (targetIdx < 0 || targetIdx >= steps.length) return;
    const [item] = steps.splice(index, 1);
    steps.splice(targetIdx, 0, item);
    steps.forEach((s, i) => {
      s.stepOrder = i;
    });
    setDirty(true);
    renderFlowCanvas();
    renderStepInspector();
  }

  function deleteStep(stepKey) {
    const step = draftState.steps.find((s) => s.stepKey === stepKey);
    if (!step) return;
    window.FlowUI.confirmAction({
      title: `Delete Step "${step.name}"?`,
      message: "Removing this step also removes transitions connected to it. You can reconnect surrounding steps afterward.",
      confirmLabel: "Delete Step",
      confirmClass: "ff-btn-danger",
      onConfirm: (modal) => {
        draftState.steps = draftState.steps.filter((s) => s.stepKey !== stepKey);
        draftState.transitions = draftState.transitions.filter(
          (t) => t.fromStepKey !== stepKey && t.toStepKey !== stepKey
        );
        if (selectedStepKey === stepKey) {
          selectedStepKey = draftState.steps[0]?.stepKey || null;
        }
        modal.hide();
        setDirty(true);
        renderFlowCanvas();
        renderStepInspector();
      }
    });
  }

  function buildTargetStepOptions(selectedKey, excludeKey) {
    const options = ['<option value="">Select target step...</option>'];
    (draftState.steps || [])
      .filter((s) => s.stepKey !== excludeKey && s.stepType !== "START")
      .forEach((s) => {
        const sel = s.stepKey === selectedKey ? "selected" : "";
        options.push(`<option value="${escapeHtml(s.stepKey)}" ${sel}>${escapeHtml(s.name)} (${escapeHtml(s.stepType)})</option>`);
      });
    return options.join("");
  }

  function getConditionFieldChoices() {
    const formFields = (draftState.form?.fields || []).map((f) => ({
      key: f.fieldKey,
      label: `${f.label} (${f.fieldKey})`
    }));
    return [
      ...formFields,
      { key: "request.department", label: "Requester Department (request.department)" },
      { key: "request.priority", label: "Request Priority (request.priority)" }
    ];
  }

  function renderStepInspector() {
    const host = document.getElementById("ff-step-inspector");
    const keyBadge = document.getElementById("ff-inspector-step-key");
    if (!host || !draftState) return;

    const step = (draftState.steps || []).find((s) => s.stepKey === selectedStepKey);
    if (!step) {
      if (keyBadge) keyBadge.textContent = "";
      host.innerHTML = renderEmptyState({
        title: "Select a workflow step",
        description: "Click any step in the Visual Flow diagram to configure its settings and transitions."
      });
      return;
    }

    if (keyBadge) keyBadge.textContent = `Key: ${step.stepKey}`;
    const disabledAttr = isEditable ? "" : "disabled";
    const outgoing = draftState.transitions.filter((t) => t.fromStepKey === step.stepKey);

    let typeSpecificHtml = "";

    if (step.stepType === "START") {
      const nextTrans = outgoing[0] || { toStepKey: "", label: "Submit" };
      typeSpecificHtml = `
        <hr>
        <h6 class="fw-bold small text-uppercase text-muted mb-2">Initial Routing</h6>
        <div class="mb-2">
          <label for="insp-next-step" class="ff-form-label">First Step After Submission</label>
          <select id="insp-next-step" class="form-select ff-form-select" ${disabledAttr}>
            ${buildTargetStepOptions(nextTrans.toStepKey, step.stepKey)}
          </select>
        </div>
      `;
    } else if (step.stepType === "APPROVAL") {
      const nextTrans = outgoing[0] || { toStepKey: "", label: "Approved" };
      const roleOptions = ["ADMIN", "MANAGER", "APPROVER", "REQUESTER"]
        .map((r) => `<option value="${r}" ${step.assigneeRole === r ? "selected" : ""}>${r}</option>`)
        .join("");
      const userOptions = [
        '<option value="">Select user...</option>',
        ...orgUsers.map(
          (u) =>
            `<option value="${escapeHtml(u.id)}" ${step.assigneeUserId === u.id ? "selected" : ""}>${escapeHtml(u.fullName)} (${escapeHtml(u.email)})</option>`
        )
      ].join("");

      typeSpecificHtml = `
        <hr>
        <h6 class="fw-bold small text-uppercase text-muted mb-3">Approval Configuration</h6>
        <div class="row g-2 mb-3">
          <div class="col-md-6">
            <label for="insp-assignee-type" class="ff-form-label">Assignee Type</label>
            <select id="insp-assignee-type" class="form-select ff-form-select" ${disabledAttr}>
              <option value="ROLE" ${step.assigneeType === "ROLE" ? "selected" : ""}>Role</option>
              <option value="DEPARTMENT_MANAGER" ${step.assigneeType === "DEPARTMENT_MANAGER" ? "selected" : ""}>Department Manager</option>
              <option value="USER" ${step.assigneeType === "USER" ? "selected" : ""}>Specific User</option>
              <option value="REQUESTER" ${step.assigneeType === "REQUESTER" ? "selected" : ""}>Requester</option>
            </select>
          </div>
          <div class="col-md-6">
            <label for="insp-approval-policy" class="ff-form-label">Approval Policy</label>
            <select id="insp-approval-policy" class="form-select ff-form-select" ${disabledAttr}>
              <option value="ANY_ONE" ${step.approvalPolicy === "ANY_ONE" ? "selected" : ""}>ANY_ONE (Any assigned approver)</option>
              <option value="ALL_APPROVERS" ${step.approvalPolicy === "ALL_APPROVERS" ? "selected" : ""}>ALL_APPROVERS (All must approve)</option>
            </select>
          </div>
        </div>

        <div class="mb-3 ${step.assigneeType === "ROLE" ? "" : "d-none"}" id="insp-role-wrap">
          <label for="insp-assignee-role" class="ff-form-label">Approver Role</label>
          <select id="insp-assignee-role" class="form-select ff-form-select" ${disabledAttr}>
            <option value="">Select role...</option>
            ${roleOptions}
          </select>
        </div>

        <div class="mb-3 ${step.assigneeType === "USER" ? "" : "d-none"}" id="insp-user-wrap">
          <label for="insp-assignee-user" class="ff-form-label">Specific Approver</label>
          <select id="insp-assignee-user" class="form-select ff-form-select" ${disabledAttr}>
            ${userOptions}
          </select>
        </div>

        <div class="row g-2 mb-3">
          <div class="col-md-6">
            <label for="insp-deadline" class="ff-form-label">Approval Deadline (Hours)</label>
            <input type="number" id="insp-deadline" class="form-control ff-form-control" min="1" value="${escapeHtml(step.approvalDeadlineHours || 24)}" ${disabledAttr}>
          </div>
          <div class="col-md-6 d-flex flex-column justify-content-end gap-1">
            <label class="form-check small">
              <input class="form-check-input" type="checkbox" id="insp-required" ${step.required !== false ? "checked" : ""} ${disabledAttr}>
              <span>Required Step</span>
            </label>
            <label class="form-check small">
              <input class="form-check-input" type="checkbox" id="insp-reassign" ${step.allowReassignment !== false ? "checked" : ""} ${disabledAttr}>
              <span>Allow Task Reassignment</span>
            </label>
          </div>
        </div>

        <div class="row g-2">
          <div class="col-md-7">
            <label for="insp-next-step" class="ff-form-label">Next Step On Approval</label>
            <select id="insp-next-step" class="form-select ff-form-select" ${disabledAttr}>
              ${buildTargetStepOptions(nextTrans.toStepKey, step.stepKey)}
            </select>
          </div>
          <div class="col-md-5">
            <label for="insp-next-label" class="ff-form-label">Transition Label</label>
            <input type="text" id="insp-next-label" class="form-control ff-form-control" value="${escapeHtml(nextTrans.label || "Approved")}" maxlength="120" ${disabledAttr}>
          </div>
        </div>
      `;
    } else if (step.stepType === "CONDITION") {
      const trueBranch = outgoing.find((t) => t.routeType === "CONDITION_TRUE") || {
        fromStepKey: step.stepKey,
        toStepKey: "",
        label: "Condition Met",
        routeType: "CONDITION_TRUE",
        conditionGroup: { logic: "AND", rules: [{ fieldKey: "", fieldType: "NUMBER", operator: "GREATER_THAN", value: "" }] }
      };
      const falseBranch = outgoing.find(
        (t) => t.routeType === "CONDITION_FALSE" || t.routeType === "DEFAULT"
      ) || {
        fromStepKey: step.stepKey,
        toStepKey: "",
        label: "Else",
        routeType: "CONDITION_FALSE",
        conditionGroup: null
      };

      const rules = trueBranch.conditionGroup?.rules || [];
      const fieldChoices = getConditionFieldChoices();

      const rulesHtml = rules
        .map((rule, rIdx) => {
          const fieldOpts = [
            '<option value="">Select field...</option>',
            ...fieldChoices.map(
              (fc) => `<option value="${escapeHtml(fc.key)}" ${fc.key === rule.fieldKey ? "selected" : ""}>${escapeHtml(fc.label)}</option>`
            )
          ].join("");
          const typeOpts = CONDITION_FIELD_TYPES.map(
            (ft) => `<option value="${ft}" ${ft === rule.fieldType ? "selected" : ""}>${ft}</option>`
          ).join("");
          const opOpts = CONDITION_OPERATORS.map(
            ([val, lbl]) => `<option value="${val}" ${val === rule.operator ? "selected" : ""}>${escapeHtml(lbl)}</option>`
          ).join("");
          const hideValue = rule.operator === "IS_EMPTY" || rule.operator === "IS_NOT_EMPTY";

          return `
          <div class="border rounded p-2 mb-2 bg-light ff-cond-rule-row" data-rule-idx="${rIdx}">
            <div class="row g-2 align-items-center">
              <div class="col-md-4">
                <select class="form-select form-select-sm ff-form-select ff-rule-field" ${disabledAttr}>${fieldOpts}</select>
              </div>
              <div class="col-md-3">
                <select class="form-select form-select-sm ff-form-select ff-rule-type" ${disabledAttr}>${typeOpts}</select>
              </div>
              <div class="col-md-4">
                <select class="form-select form-select-sm ff-form-select ff-rule-op" ${disabledAttr}>${opOpts}</select>
              </div>
              <div class="col-md-1 text-end">
                ${isEditable && rules.length > 1 ? `<button type="button" class="btn btn-sm btn-link text-danger p-0 ff-del-rule" data-rule-idx="${rIdx}">✕</button>` : ""}
              </div>
              <div class="col-12 ${hideValue ? "d-none" : ""}">
                <input type="text" class="form-control form-control-sm ff-form-control ff-rule-val" value="${escapeHtml(rule.value || "")}" placeholder="Comparison value (e.g. 10000 or Confidential)" ${disabledAttr}>
              </div>
            </div>
          </div>
        `;
        })
        .join("");

      typeSpecificHtml = `
        <hr>
        <div class="d-flex justify-content-between align-items-center mb-2">
          <h6 class="fw-bold small text-uppercase text-muted mb-0">Safe Conditional Routing</h6>
          <select id="insp-cond-logic" class="form-select form-select-sm ff-form-select" style="width: 110px;" ${disabledAttr}>
            <option value="AND" ${trueBranch.conditionGroup?.logic === "AND" ? "selected" : ""}>Match ALL (AND)</option>
            <option value="OR" ${trueBranch.conditionGroup?.logic === "OR" ? "selected" : ""}>Match ANY (OR)</option>
          </select>
        </div>

        <div id="insp-cond-rules">${rulesHtml}</div>
        ${isEditable ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm mb-3" id="insp-add-rule-btn">+ Add Rule</button>` : ""}

        <div class="row g-2 mb-2">
          <div class="col-md-7">
            <label for="insp-true-target" class="ff-form-label">THEN (Condition Met) → Step</label>
            <select id="insp-true-target" class="form-select ff-form-select" ${disabledAttr}>
              ${buildTargetStepOptions(trueBranch.toStepKey, step.stepKey)}
            </select>
          </div>
          <div class="col-md-5">
            <label for="insp-true-label" class="ff-form-label">THEN Label</label>
            <input type="text" id="insp-true-label" class="form-control ff-form-control" value="${escapeHtml(trueBranch.label || "If True")}" maxlength="120" ${disabledAttr}>
          </div>
        </div>

        <div class="row g-2">
          <div class="col-md-7">
            <label for="insp-false-target" class="ff-form-label">ELSE (Fallback) → Step</label>
            <select id="insp-false-target" class="form-select ff-form-select" ${disabledAttr}>
              ${buildTargetStepOptions(falseBranch.toStepKey, step.stepKey)}
            </select>
          </div>
          <div class="col-md-5">
            <label for="insp-false-label" class="ff-form-label">ELSE Label</label>
            <input type="text" id="insp-false-label" class="form-control ff-form-control" value="${escapeHtml(falseBranch.label || "Else")}" maxlength="120" ${disabledAttr}>
          </div>
        </div>
      `;
    } else if (step.stepType === "END") {
      typeSpecificHtml = `
        <hr>
        <p class="small text-secondary mb-0">Terminal step. Workflows complete when an active execution reaches this node.</p>
      `;
    }

    host.innerHTML = `
      <div class="mb-3">
        <label for="insp-step-name" class="ff-form-label">Step Name</label>
        <input type="text" id="insp-step-name" class="form-control ff-form-control" value="${escapeHtml(step.name)}" maxlength="150" ${disabledAttr}>
      </div>
      <div class="mb-0">
        <label for="insp-step-desc" class="ff-form-label">Description</label>
        <textarea id="insp-step-desc" class="form-control ff-form-control" rows="2" maxlength="500" ${disabledAttr}>${escapeHtml(step.description || "")}</textarea>
      </div>
      ${typeSpecificHtml}
    `;

    if (!isEditable) return;

    document.getElementById("insp-step-name")?.addEventListener("input", (e) => {
      step.name = e.target.value;
      setDirty(true);
      renderFlowCanvas();
    });
    document.getElementById("insp-step-desc")?.addEventListener("input", (e) => {
      step.description = e.target.value;
      setDirty(true);
    });

    if (step.stepType === "START") {
      document.getElementById("insp-next-step")?.addEventListener("change", (e) => {
        upsertSingleTransition(step.stepKey, e.target.value, "Submit");
      });
    } else if (step.stepType === "APPROVAL") {
      document.getElementById("insp-assignee-type")?.addEventListener("change", (e) => {
        step.assigneeType = e.target.value;
        if (step.assigneeType !== "ROLE") step.assigneeRole = null;
        if (step.assigneeType !== "USER") {
          step.assigneeUserId = null;
          step.assigneeUserName = null;
        }
        setDirty(true);
        renderFlowCanvas();
        renderStepInspector();
      });
      document.getElementById("insp-assignee-role")?.addEventListener("change", (e) => {
        step.assigneeRole = e.target.value || null;
        setDirty(true);
        renderFlowCanvas();
      });
      document.getElementById("insp-assignee-user")?.addEventListener("change", (e) => {
        step.assigneeUserId = e.target.value || null;
        const found = orgUsers.find((u) => u.id === step.assigneeUserId);
        step.assigneeUserName = found ? found.fullName : null;
        setDirty(true);
        renderFlowCanvas();
      });
      document.getElementById("insp-approval-policy")?.addEventListener("change", (e) => {
        step.approvalPolicy = e.target.value;
        setDirty(true);
        renderFlowCanvas();
      });
      document.getElementById("insp-deadline")?.addEventListener("input", (e) => {
        const val = Number(e.target.value);
        step.approvalDeadlineHours = val > 0 ? val : null;
        setDirty(true);
      });
      document.getElementById("insp-required")?.addEventListener("change", (e) => {
        step.required = e.target.checked;
        setDirty(true);
      });
      document.getElementById("insp-reassign")?.addEventListener("change", (e) => {
        step.allowReassignment = e.target.checked;
        setDirty(true);
      });
      const updateApprovalRoute = () => {
        const target = document.getElementById("insp-next-step")?.value || "";
        const label = document.getElementById("insp-next-label")?.value || "Approved";
        upsertSingleTransition(step.stepKey, target, label);
      };
      document.getElementById("insp-next-step")?.addEventListener("change", updateApprovalRoute);
      document.getElementById("insp-next-label")?.addEventListener("input", updateApprovalRoute);
    } else if (step.stepType === "CONDITION") {
      const syncConditionTransitions = () => {
        const logic = document.getElementById("insp-cond-logic")?.value || "AND";
        const trueTarget = document.getElementById("insp-true-target")?.value || "";
        const trueLabel = document.getElementById("insp-true-label")?.value.trim() || "If True";
        const falseTarget = document.getElementById("insp-false-target")?.value || "";
        const falseLabel = document.getElementById("insp-false-label")?.value.trim() || "Else";

        const rules = Array.from(document.querySelectorAll(".ff-cond-rule-row")).map((row) => ({
          fieldKey: row.querySelector(".ff-rule-field").value,
          fieldType: row.querySelector(".ff-rule-type").value,
          operator: row.querySelector(".ff-rule-op").value,
          value: row.querySelector(".ff-rule-val")?.value.trim() || null
        }));

        draftState.transitions = draftState.transitions.filter((t) => t.fromStepKey !== step.stepKey);
        if (trueTarget) {
          draftState.transitions.push({
            fromStepKey: step.stepKey,
            toStepKey: trueTarget,
            label: trueLabel,
            routeType: "CONDITION_TRUE",
            conditionGroup: { logic, rules },
            priorityOrder: 0
          });
        }
        if (falseTarget) {
          draftState.transitions.push({
            fromStepKey: step.stepKey,
            toStepKey: falseTarget,
            label: falseLabel,
            routeType: "CONDITION_FALSE",
            conditionGroup: null,
            priorityOrder: 1
          });
        }
        setDirty(true);
        renderFlowCanvas();
      };

      document.getElementById("insp-cond-logic")?.addEventListener("change", syncConditionTransitions);
      document.getElementById("insp-true-target")?.addEventListener("change", syncConditionTransitions);
      document.getElementById("insp-true-label")?.addEventListener("input", syncConditionTransitions);
      document.getElementById("insp-false-target")?.addEventListener("change", syncConditionTransitions);
      document.getElementById("insp-false-label")?.addEventListener("input", syncConditionTransitions);

      host.querySelectorAll(".ff-rule-field, .ff-rule-type, .ff-rule-op, .ff-rule-val").forEach((el) => {
        el.addEventListener("change", (e) => {
          if (e.target.classList.contains("ff-rule-op")) {
            syncConditionTransitions();
            renderStepInspector();
            return;
          }
          syncConditionTransitions();
        });
        el.addEventListener("input", syncConditionTransitions);
      });

      document.getElementById("insp-add-rule-btn")?.addEventListener("click", () => {
        let trueTrans = draftState.transitions.find(
          (t) => t.fromStepKey === step.stepKey && t.routeType === "CONDITION_TRUE"
        );
        if (!trueTrans) {
          const fallbackTarget = draftState.steps.find((s) => s.stepType === "END")?.stepKey || "";
          trueTrans = {
            fromStepKey: step.stepKey,
            toStepKey: fallbackTarget,
            label: "If True",
            routeType: "CONDITION_TRUE",
            conditionGroup: { logic: "AND", rules: [] },
            priorityOrder: 0
          };
          draftState.transitions.push(trueTrans);
        }
        trueTrans.conditionGroup = trueTrans.conditionGroup || { logic: "AND", rules: [] };
        trueTrans.conditionGroup.rules.push({
          fieldKey: draftState.form?.fields?.[0]?.fieldKey || "",
          fieldType: "TEXT",
          operator: "EQUALS",
          value: ""
        });
        setDirty(true);
        renderStepInspector();
        renderFlowCanvas();
      });

      host.querySelectorAll(".ff-del-rule").forEach((btn) => {
        btn.addEventListener("click", () => {
          const idx = Number(btn.dataset.ruleIdx);
          const trueTrans = draftState.transitions.find(
            (t) => t.fromStepKey === step.stepKey && t.routeType === "CONDITION_TRUE"
          );
          if (trueTrans?.conditionGroup?.rules) {
            trueTrans.conditionGroup.rules.splice(idx, 1);
            setDirty(true);
            renderStepInspector();
            renderFlowCanvas();
          }
        });
      });
    }
  }

  function upsertSingleTransition(fromKey, toKey, label) {
    draftState.transitions = draftState.transitions.filter((t) => t.fromStepKey !== fromKey);
    if (toKey) {
      draftState.transitions.push({
        fromStepKey: fromKey,
        toStepKey: toKey,
        label: label || "Next",
        routeType: "NEXT",
        conditionGroup: null,
        priorityOrder: 0
      });
    }
    setDirty(true);
    renderFlowCanvas();
  }

  function addStep(stepType) {
    if (!isEditable) return;
    const key = `${stepType.toLowerCase()}_${Date.now().toString(36).slice(-4)}`;
    const endIndex = draftState.steps.findIndex((s) => s.stepType === "END");
    const insertAt = endIndex >= 0 ? endIndex : draftState.steps.length;

    const newStep =
      stepType === "APPROVAL"
        ? {
            stepKey: key,
            name: "New Approval Step",
            description: "Review and approve request",
            stepType: "APPROVAL",
            stepOrder: insertAt,
            assigneeType: "ROLE",
            assigneeRole: "APPROVER",
            assigneeUserId: null,
            assigneeUserName: null,
            approvalPolicy: "ANY_ONE",
            approvalDeadlineHours: 24,
            required: true,
            allowReassignment: true
          }
        : {
            stepKey: key,
            name: "Condition Check",
            description: "Route conditionally based on request form data",
            stepType: "CONDITION",
            stepOrder: insertAt,
            required: true,
            allowReassignment: false
          };

    draftState.steps.splice(insertAt, 0, newStep);
    draftState.steps.forEach((s, i) => {
      s.stepOrder = i;
    });

    // Auto-wire cleanly from previous step to newStep and from newStep to END if END exists
    const prevStep = draftState.steps[insertAt - 1];
    const endStep = draftState.steps.find((s) => s.stepType === "END");
    if (prevStep && prevStep.stepType !== "CONDITION") {
      draftState.transitions = draftState.transitions.filter((t) => t.fromStepKey !== prevStep.stepKey);
      draftState.transitions.push({
        fromStepKey: prevStep.stepKey,
        toStepKey: key,
        label: "Next",
        routeType: "NEXT",
        conditionGroup: null,
        priorityOrder: 0
      });
    }
    if (endStep) {
      if (stepType === "APPROVAL") {
        draftState.transitions.push({
          fromStepKey: key,
          toStepKey: endStep.stepKey,
          label: "Approved",
          routeType: "NEXT",
          conditionGroup: null,
          priorityOrder: 0
        });
      } else {
        draftState.transitions.push({
          fromStepKey: key,
          toStepKey: endStep.stepKey,
          label: "If True",
          routeType: "CONDITION_TRUE",
          conditionGroup: {
            logic: "AND",
            rules: [
              {
                fieldKey: draftState.form?.fields?.[0]?.fieldKey || "",
                fieldType: "TEXT",
                operator: "IS_NOT_EMPTY",
                value: ""
              }
            ]
          },
          priorityOrder: 0
        });
        draftState.transitions.push({
          fromStepKey: key,
          toStepKey: endStep.stepKey,
          label: "Else",
          routeType: "CONDITION_FALSE",
          conditionGroup: null,
          priorityOrder: 1
        });
      }
    }

    selectedStepKey = key;
    setDirty(true);
    renderFlowCanvas();
    renderStepInspector();
  }

  function renderFormBuilder() {
    if (!draftState) return;
    const formDef = draftState.form || { title: "Request Details", description: "", fields: [] };
    draftState.form = formDef;
    const fields = formDef.fields || [];

    const titleInput = document.getElementById("ff-form-title");
    const descInput = document.getElementById("ff-form-desc");
    if (titleInput) {
      titleInput.value = formDef.title || "";
      titleInput.disabled = !isEditable;
    }
    if (descInput) {
      descInput.value = formDef.description || "";
      descInput.disabled = !isEditable;
    }

    const listHost = document.getElementById("ff-form-field-list");
    if (listHost) {
      if (fields.length === 0) {
        listHost.innerHTML = `<div class="small text-muted p-2 border rounded bg-light">No fields yet. Click + Add Field.</div>`;
      } else {
        listHost.innerHTML = fields
          .map(
            (f, idx) => `
          <div class="ff-form-field-item ${idx === selectedFieldIndex ? "active" : ""}" data-field-idx="${idx}">
            <div class="d-flex justify-content-between align-items-center">
              <span class="fw-semibold small text-truncate">${escapeHtml(f.label)}</span>
              <span class="ff-badge ff-badge-neutral">${escapeHtml(f.fieldType)}</span>
            </div>
            <div class="d-flex justify-content-between align-items-center mt-1">
              <span class="text-muted" style="font-size: 0.74rem;">${escapeHtml(f.fieldKey)}${f.required ? " • Required" : ""}</span>
              ${
                isEditable
                  ? `<div class="d-flex gap-1 ff-field-actions">
                      ${idx > 0 ? `<button type="button" class="btn btn-light btn-sm border py-0 px-1 ff-field-up" data-idx="${idx}">↑</button>` : ""}
                      ${idx < fields.length - 1 ? `<button type="button" class="btn btn-light btn-sm border py-0 px-1 ff-field-down" data-idx="${idx}">↓</button>` : ""}
                      <button type="button" class="btn btn-light btn-sm border text-danger py-0 px-1 ff-field-del" data-idx="${idx}">✕</button>
                    </div>`
                  : ""
              }
            </div>
          </div>
        `
          )
          .join("");

        listHost.querySelectorAll(".ff-form-field-item").forEach((el) => {
          el.addEventListener("click", () => {
            selectedFieldIndex = Number(el.dataset.fieldIdx);
            renderFormBuilder();
          });
        });
        listHost.querySelectorAll(".ff-field-up").forEach((btn) => {
          btn.addEventListener("click", (e) => {
            e.stopPropagation();
            moveField(Number(btn.dataset.idx), -1);
          });
        });
        listHost.querySelectorAll(".ff-field-down").forEach((btn) => {
          btn.addEventListener("click", (e) => {
            e.stopPropagation();
            moveField(Number(btn.dataset.idx), 1);
          });
        });
        listHost.querySelectorAll(".ff-field-del").forEach((btn) => {
          btn.addEventListener("click", (e) => {
            e.stopPropagation();
            deleteField(Number(btn.dataset.idx));
          });
        });
      }
    }

    renderFieldEditor();
    renderLiveFormPreview();
  }

  function moveField(idx, delta) {
    const fields = draftState.form.fields;
    const nextIdx = idx + delta;
    if (nextIdx < 0 || nextIdx >= fields.length) return;
    const [item] = fields.splice(idx, 1);
    fields.splice(nextIdx, 0, item);
    fields.forEach((f, i) => {
      f.displayOrder = i;
    });
    selectedFieldIndex = nextIdx;
    setDirty(true);
    renderFormBuilder();
  }

  function deleteField(idx) {
    const fields = draftState.form.fields;
    const target = fields[idx];
    if (!target) return;
    window.FlowUI.confirmAction({
      title: `Remove Field "${target.label}"?`,
      message: "If any condition rules reference this field key, remember to update those rules before publishing.",
      confirmLabel: "Remove Field",
      confirmClass: "ff-btn-danger",
      onConfirm: (modal) => {
        fields.splice(idx, 1);
        fields.forEach((f, i) => {
          f.displayOrder = i;
        });
        selectedFieldIndex = Math.max(0, Math.min(selectedFieldIndex, fields.length - 1));
        modal.hide();
        setDirty(true);
        renderFormBuilder();
      }
    });
  }

  function renderFieldEditor() {
    const host = document.getElementById("ff-form-field-editor");
    if (!host) return;
    const fields = draftState.form?.fields || [];
    const field = fields[selectedFieldIndex];
    if (!field) {
      host.innerHTML = `<div class="small text-muted p-3 border rounded bg-light">Select or add a form field to edit its properties.</div>`;
      return;
    }

    const dis = isEditable ? "" : "disabled";
    const needsOptions = field.fieldType === "SELECT" || field.fieldType === "RADIO";
    const isNumber = field.fieldType === "NUMBER";
    const isText = field.fieldType === "TEXT" || field.fieldType === "TEXTAREA";

    host.innerHTML = `
      <div class="border rounded p-3 bg-light">
        <div class="row g-2 mb-2">
          <div class="col-md-6">
            <label for="fld-label" class="ff-form-label">Label</label>
            <input type="text" id="fld-label" class="form-control form-control-sm ff-form-control" value="${escapeHtml(field.label)}" ${dis}>
          </div>
          <div class="col-md-6">
            <label for="fld-key" class="ff-form-label">Field Key</label>
            <input type="text" id="fld-key" class="form-control form-control-sm ff-form-control" value="${escapeHtml(field.fieldKey)}" ${dis}>
          </div>
        </div>
        <div class="row g-2 mb-2">
          <div class="col-md-6">
            <label for="fld-type" class="ff-form-label">Field Type</label>
            <select id="fld-type" class="form-select form-select-sm ff-form-select" ${dis}>
              ${FORM_FIELD_TYPES.map((t) => `<option value="${t}" ${t === field.fieldType ? "selected" : ""}>${t}</option>`).join("")}
            </select>
          </div>
          <div class="col-md-6 d-flex align-items-end">
            <label class="form-check small mb-1">
              <input class="form-check-input" type="checkbox" id="fld-required" ${field.required ? "checked" : ""} ${dis}>
              <span>Required field</span>
            </label>
          </div>
        </div>
        <div class="row g-2 mb-2">
          <div class="col-md-6">
            <label for="fld-placeholder" class="ff-form-label">Placeholder</label>
            <input type="text" id="fld-placeholder" class="form-control form-control-sm ff-form-control" value="${escapeHtml(field.placeholder || "")}" ${dis}>
          </div>
          <div class="col-md-6">
            <label for="fld-default" class="ff-form-label">Default Value</label>
            <input type="text" id="fld-default" class="form-control form-control-sm ff-form-control" value="${escapeHtml(field.defaultValue || "")}" ${dis}>
          </div>
        </div>
        <div class="mb-2">
          <label for="fld-desc" class="ff-form-label">Help Text / Description</label>
          <input type="text" id="fld-desc" class="form-control form-control-sm ff-form-control" value="${escapeHtml(field.description || "")}" ${dis}>
        </div>
        ${
          needsOptions
            ? `
          <div class="mb-2">
            <label for="fld-options" class="ff-form-label">Options (comma-separated)</label>
            <input type="text" id="fld-options" class="form-control form-control-sm ff-form-control" value="${escapeHtml((field.options || []).join(", "))}" placeholder="Option 1, Option 2" ${dis}>
          </div>
        `
            : ""
        }
        ${
          isNumber
            ? `
          <div class="row g-2">
            <div class="col-6">
              <label for="fld-min-val" class="ff-form-label">Min Value</label>
              <input type="number" id="fld-min-val" class="form-control form-control-sm ff-form-control" value="${escapeHtml(field.validation?.minValue ?? "")}" ${dis}>
            </div>
            <div class="col-6">
              <label for="fld-max-val" class="ff-form-label">Max Value</label>
              <input type="number" id="fld-max-val" class="form-control form-control-sm ff-form-control" value="${escapeHtml(field.validation?.maxValue ?? "")}" ${dis}>
            </div>
          </div>
        `
            : ""
        }
        ${
          isText
            ? `
          <div class="row g-2">
            <div class="col-6">
              <label for="fld-min-len" class="ff-form-label">Min Length</label>
              <input type="number" id="fld-min-len" class="form-control form-control-sm ff-form-control" min="0" value="${escapeHtml(field.validation?.minLength ?? "")}" ${dis}>
            </div>
            <div class="col-6">
              <label for="fld-max-len" class="ff-form-label">Max Length</label>
              <input type="number" id="fld-max-len" class="form-control form-control-sm ff-form-control" min="1" value="${escapeHtml(field.validation?.maxLength ?? "")}" ${dis}>
            </div>
          </div>
        `
            : ""
        }
      </div>
    `;

    if (!isEditable) return;

    document.getElementById("fld-label")?.addEventListener("input", (e) => {
      field.label = e.target.value;
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("fld-key")?.addEventListener("input", (e) => {
      field.fieldKey = e.target.value.trim();
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("fld-type")?.addEventListener("change", (e) => {
      field.fieldType = e.target.value;
      if ((field.fieldType === "SELECT" || field.fieldType === "RADIO") && (!field.options || field.options.length === 0)) {
        field.options = ["Option 1", "Option 2"];
      }
      setDirty(true);
      renderFormBuilder();
    });
    document.getElementById("fld-required")?.addEventListener("change", (e) => {
      field.required = e.target.checked;
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("fld-placeholder")?.addEventListener("input", (e) => {
      field.placeholder = e.target.value;
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("fld-default")?.addEventListener("input", (e) => {
      field.defaultValue = e.target.value;
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("fld-desc")?.addEventListener("input", (e) => {
      field.description = e.target.value;
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("fld-options")?.addEventListener("input", (e) => {
      field.options = e.target.value
        .split(",")
        .map((s) => s.trim())
        .filter(Boolean);
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("fld-min-val")?.addEventListener("input", (e) => {
      field.validation = field.validation || {};
      field.validation.minValue = e.target.value === "" ? null : Number(e.target.value);
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("fld-max-val")?.addEventListener("input", (e) => {
      field.validation = field.validation || {};
      field.validation.maxValue = e.target.value === "" ? null : Number(e.target.value);
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("fld-min-len")?.addEventListener("input", (e) => {
      field.validation = field.validation || {};
      field.validation.minLength = e.target.value === "" ? null : Number(e.target.value);
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("fld-max-len")?.addEventListener("input", (e) => {
      field.validation = field.validation || {};
      field.validation.maxLength = e.target.value === "" ? null : Number(e.target.value);
      setDirty(true);
      renderLiveFormPreview();
    });
  }

  function renderLiveFormPreview() {
    const previewHost = document.getElementById("ff-form-live-preview");
    if (previewHost && window.FlowFormRenderer) {
      window.FlowFormRenderer.renderForm(previewHost, draftState?.form, { previewMode: true });
    }
  }

  function renderSettingsTab() {
    if (!draftState) return;
    const fields = [
      ["wf-name", draftState.name || ""],
      ["wf-code", draftState.code || ""],
      ["wf-category", draftState.category || ""],
      ["wf-description", draftState.description || ""],
      ["wf-sla-target", draftState.slaConfig?.defaultTargetHours ?? ""],
      ["wf-sla-reminder", draftState.slaConfig?.reminderBeforeHours ?? ""]
    ];
    fields.forEach(([id, val]) => {
      const el = document.getElementById(id);
      if (el) {
        el.value = val;
        el.disabled = !isEditable;
      }
    });
    const escCheck = document.getElementById("wf-sla-escalation");
    if (escCheck) {
      escCheck.checked = Boolean(draftState.slaConfig?.escalationEnabled);
      escCheck.disabled = !isEditable;
    }
  }

  function addFormField() {
    if (!isEditable) return;
    draftState.form = draftState.form || { title: "Request Details", description: "", fields: [] };
    const idx = draftState.form.fields.length;
    const key = `field_${idx + 1}`;
    draftState.form.fields.push({
      fieldKey: key,
      label: `Field ${idx + 1}`,
      fieldType: "TEXT",
      description: "",
      placeholder: "",
      defaultValue: "",
      required: false,
      options: [],
      validation: null,
      displayOrder: idx
    });
    selectedFieldIndex = idx;
    setDirty(true);
    renderFormBuilder();
  }

  function hasDuplicateFormKeys() {
    const seen = new Set();
    for (const f of draftState.form?.fields || []) {
      const lower = (f.fieldKey || "").trim().toLowerCase();
      if (!lower || seen.has(lower)) {
        return f.fieldKey || "(blank)";
      }
      seen.add(lower);
    }
    return null;
  }

  async function saveDraft(showToast = true) {
    if (!isEditable) return null;
    const dupKey = hasDuplicateFormKeys();
    if (dupKey) {
      window.FlowUI.toast(`Duplicate or empty form field key: "${dupKey}".`, "danger");
      return null;
    }

    showAlert("");
    const saveBtn = document.getElementById("ff-save-draft-btn");
    window.FlowUI.setButtonLoading(saveBtn, true, "Saving...");
    try {
      const res = await window.FlowApi.updateWorkflow(workflowId, draftState);
      hydrateFromWorkflow(res.data);
      setDirty(false);
      if (showToast) {
        window.FlowUI.toast(
          `Saved as v${res.data.activeVersion.versionNumber} (${res.data.activeVersion.status}).`,
          "success"
        );
      }
      return res.data;
    } catch (err) {
      const msg = err.fieldErrors ? Object.values(err.fieldErrors).join(" ") : err.message;
      showAlert(msg || "Could not save workflow.");
      window.FlowUI.toast(msg || "Save failed.", "danger");
      return null;
    } finally {
      window.FlowUI.setButtonLoading(saveBtn, false);
    }
  }

  async function runValidation() {
    if (isDirty) {
      const saved = await saveDraft(false);
      if (!saved) return null;
    }
    try {
      const res = await window.FlowApi.validateWorkflow(workflowId);
      renderValidationPanel(res.data);
      if (res.data.valid) {
        window.FlowUI.toast("Workflow validation passed!", "success");
      } else {
        window.FlowUI.toast(`Validation found ${res.data.errors.length} error(s).`, "warning");
      }
      return res.data;
    } catch (err) {
      window.FlowUI.toast(err.message || "Validation failed.", "danger");
      return null;
    }
  }

  async function openVersionHistoryModal() {
    try {
      const res = await window.FlowApi.listWorkflowVersions(workflowId);
      const versions = res.data || [];
      const versionOptions = versions
        .map((v) => `<option value="${escapeHtml(v.versionNumber)}">v${escapeHtml(v.versionNumber)} (${escapeHtml(v.status)})</option>`)
        .join("");

      const compareSection =
        versions.length >= 2
          ? `
            <div class="border rounded p-2 mb-3 bg-light">
              <div class="small fw-bold mb-2">Compare Versions</div>
              <div class="d-flex flex-wrap align-items-center gap-2">
                <select id="ff-ver-from" class="form-select form-select-sm" style="width:auto;">${versionOptions}</select>
                <span class="small text-muted">to</span>
                <select id="ff-ver-to" class="form-select form-select-sm" style="width:auto;">${versionOptions}</select>
                <button type="button" class="ff-btn ff-btn-outline ff-btn-sm" id="ff-ver-compare-btn">Compare</button>
              </div>
              <div id="ff-ver-compare-result" class="mt-2 d-none"></div>
            </div>
          `
          : "";

      const modal = window.FlowUI.openModal({
        title: `Version History — ${workflow.name}`,
        size: "lg",
        bodyHtml:
          versions.length === 0
            ? `<div class="small text-muted">No versions available.</div>`
            : `
          ${compareSection}
          <div class="list-group">
            ${versions
              .map(
                (v) => `
              <div class="list-group-item">
                <div class="d-flex justify-content-between align-items-center mb-1">
                  <div class="d-flex align-items-center gap-2">
                    <span class="fw-bold small">Version ${escapeHtml(v.versionNumber)}</span>
                    ${statusBadge(v.status)}
                  </div>
                  ${
                    isEditable && v.versionNumber !== workflow.publishedVersionNumber
                      ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-ver-rollback-btn" data-version="${escapeHtml(v.versionNumber)}">Rollback &amp; Publish</button>`
                      : ""
                  }
                </div>
                <div class="small text-secondary">
                  Created by ${escapeHtml(v.createdByName)} on ${escapeHtml(formatDate(v.createdAt))}
                </div>
                ${
                  v.publishedAt
                    ? `<div class="small text-success">Published by ${escapeHtml(v.publishedByName)} on ${escapeHtml(formatDate(v.publishedAt))}</div>`
                    : ""
                }
                <div class="small text-muted mt-1">
                  ${escapeHtml((v.steps || []).length)} step(s) • ${escapeHtml((v.form?.fields || []).length)} form field(s)
                </div>
              </div>
            `
              )
              .join("")}
          </div>
        `
      });

      if (versions.length >= 2) {
        const fromSel = document.getElementById("ff-ver-from");
        const toSel = document.getElementById("ff-ver-to");
        if (fromSel && toSel) {
          fromSel.value = String(versions[1].versionNumber);
          toSel.value = String(versions[0].versionNumber);
        }
        document.getElementById("ff-ver-compare-btn")?.addEventListener("click", async () => {
          const out = document.getElementById("ff-ver-compare-result");
          if (!out || !fromSel || !toSel) return;
          out.classList.remove("d-none");
          out.innerHTML = `<div class="small text-muted">Comparing v${escapeHtml(fromSel.value)} and v${escapeHtml(toSel.value)}...</div>`;
          try {
            const cmpRes = await window.FlowApi.compareWorkflowVersions(workflowId, fromSel.value, toSel.value);
            const d = cmpRes.data;
            const renderGroup = (title, items, cls) =>
              items && items.length
                ? `<div class="small fw-semibold ${cls} mt-1">${escapeHtml(title)}</div><ul class="small mb-1">${items.map((x) => `<li>${escapeHtml(x)}</li>`).join("")}</ul>`
                : "";
            out.innerHTML = `
              <div class="border rounded p-2 bg-white">
                <div class="small fw-bold mb-1">${escapeHtml(d.summary)}</div>
                ${renderGroup("Steps Added", d.stepsAdded, "text-success")}
                ${renderGroup("Steps Removed", d.stepsRemoved, "text-danger")}
                ${renderGroup("Steps Modified", d.stepsModified, "text-warning")}
                ${renderGroup("Transitions Added", d.transitionsAdded, "text-success")}
                ${renderGroup("Transitions Removed", d.transitionsRemoved, "text-danger")}
                ${renderGroup("Form Fields Added", d.fieldsAdded, "text-success")}
                ${renderGroup("Form Fields Removed", d.fieldsRemoved, "text-danger")}
                ${renderGroup("Form Fields Modified", d.fieldsModified, "text-warning")}
                ${renderGroup("SLA Changes", d.slaChanges, "text-info")}
              </div>
            `;
          } catch (err) {
            out.innerHTML = `<div class="small text-danger">${escapeHtml(err.message || "Comparison failed.")}</div>`;
          }
        });
      }

      document.querySelectorAll(".ff-ver-rollback-btn").forEach((btn) => {
        btn.addEventListener("click", () => {
          const targetVer = btn.dataset.version;
          modal?.hide();
          window.FlowUI.confirmAction({
            title: `Rollback to Version ${targetVer}?`,
            message: `This preserves all existing version snapshots and publishes v${targetVer}'s configuration as a new version. In-flight requests continue on their original version.`,
            confirmLabel: "Rollback & Publish",
            confirmClass: "ff-btn-primary",
            onConfirm: async (confirmModal) => {
              confirmModal.hide();
              try {
                const rbRes = await window.FlowApi.rollbackWorkflowVersion(workflowId, targetVer);
                hydrateFromWorkflow(rbRes.data);
                setDirty(false);
                window.FlowUI.toast(`Rolled back from v${targetVer} and published as v${rbRes.data.publishedVersionNumber}!`, "success");
              } catch (err) {
                window.FlowUI.toast(err.message || "Rollback failed.", "danger");
              }
            }
          });
        });
      });
    } catch (err) {
      window.FlowUI.toast(err.message || "Could not load version history.", "danger");
    }
  }

  function hydrateFromWorkflow(wf) {
    workflow = wf;
    const v = wf.activeVersion;
    draftState = {
      name: wf.name,
      code: wf.code,
      description: wf.description,
      category: wf.category,
      slaConfig: v.slaConfig ? { ...v.slaConfig } : { defaultTargetHours: 48, reminderBeforeHours: 12, escalationEnabled: true },
      form: v.form
        ? {
            title: v.form.title,
            description: v.form.description,
            fields: (v.form.fields || []).map((f) => ({
              ...f,
              options: [...(f.options || [])],
              validation: f.validation ? { ...f.validation } : null
            }))
          }
        : { title: "Request Details", description: "", fields: [] },
      steps: (v.steps || []).map((s) => ({ ...s })),
      transitions: (v.transitions || []).map((t) => ({
        ...t,
        conditionGroup: t.conditionGroup
          ? { logic: t.conditionGroup.logic, rules: (t.conditionGroup.rules || []).map((r) => ({ ...r })) }
          : null
      }))
    };

    isEditable = isAdmin && wf.status !== "ARCHIVED";

    ["ff-ai-generate-btn", "ff-validate-btn", "ff-save-draft-btn", "ff-publish-btn", "ff-add-field-btn"].forEach((id) => {
      document.getElementById(id)?.classList.toggle("d-none", !isEditable);
    });
    document.getElementById("ff-add-step-actions")?.classList.toggle("d-none", !isEditable);

    if (!selectedStepKey || !draftState.steps.some((s) => s.stepKey === selectedStepKey)) {
      selectedStepKey = draftState.steps[0]?.stepKey || null;
    }

    updateHeader();
    renderFlowCanvas();
    renderStepInspector();
    renderFormBuilder();
    renderSettingsTab();
  }

  async function initPage() {
    if (!workflowId) {
      showAlert("Missing workflow ID in URL. Open a workflow from the Workflows directory.");
      return;
    }

    try {
      const meRes = await window.FlowApi.getCurrentUser();
      const me = meRes.data;
      window.FlowAuth.setUser(me);
      isAdmin = Boolean(me?.roles?.includes("ADMIN"));

      if (isAdmin) {
        try {
          const usersRes = await window.FlowApi.listUsers({ status: "ACTIVE", page: 0, size: 100 });
          orgUsers = usersRes.data?.items || [];
        } catch {
          orgUsers = [];
        }
      }

      const wfRes = await window.FlowApi.getWorkflow(workflowId);
      hydrateFromWorkflow(wfRes.data);
    } catch (err) {
      showAlert(err.message || "Could not load workflow configuration.");
      return;
    }

    document.getElementById("ff-add-approval-btn")?.addEventListener("click", () => addStep("APPROVAL"));
    document.getElementById("ff-add-condition-btn")?.addEventListener("click", () => addStep("CONDITION"));
    document.getElementById("ff-add-field-btn")?.addEventListener("click", addFormField);
    document.getElementById("ff-versions-btn")?.addEventListener("click", openVersionHistoryModal);
    document.getElementById("ff-validate-btn")?.addEventListener("click", runValidation);
    document.getElementById("ff-save-draft-btn")?.addEventListener("click", () => saveDraft(true));

    // Phase 12: AI Workflow Copilot integration (draft-only, human-in-the-loop)
    let pendingAiDraft = null;
    const aiModalEl = document.getElementById("ff-ai-builder-modal");
    const aiModal = aiModalEl ? new bootstrap.Modal(aiModalEl) : null;

    function openAiModal(mode = "generate") {
      if (!aiModal) return;
      pendingAiDraft = null;
      document.getElementById("ff-ai-modal-title").textContent = "✨ AI Workflow Copilot";
      document.getElementById("ff-ai-modal-controls")?.classList.remove("d-none");
      document.getElementById("ff-ai-mode-select").value = mode;
      document.getElementById("ff-ai-modal-alert")?.classList.add("d-none");
      document.getElementById("ff-ai-modal-result")?.classList.add("d-none");
      document.getElementById("ff-ai-apply-btn")?.classList.add("d-none");
      aiModal.show();
    }

    document.getElementById("ff-ai-generate-btn")?.addEventListener("click", () => openAiModal("generate"));

    document.getElementById("ff-ai-run-btn")?.addEventListener("click", async () => {
      const mode = document.getElementById("ff-ai-mode-select")?.value || "generate";
      const prompt = (document.getElementById("ff-ai-prompt-input")?.value || "").trim();
      const alertEl = document.getElementById("ff-ai-modal-alert");
      const resultEl = document.getElementById("ff-ai-modal-result");
      const applyBtn = document.getElementById("ff-ai-apply-btn");
      const runBtn = document.getElementById("ff-ai-run-btn");

      if (!prompt) {
        alertEl.textContent = "Please enter a workflow description or modification instruction.";
        alertEl.classList.remove("d-none");
        return;
      }

      alertEl.classList.add("d-none");
      runBtn.disabled = true;
      runBtn.textContent = "Generating...";
      try {
        let data;
        if (mode === "modify") {
          const res = await window.FlowApi.aiModifyWorkflow({
            workflowId,
            instruction: prompt,
            currentDraft: draftState
          });
          data = res.data;
          pendingAiDraft = data.modifiedWorkflow;
        } else {
          const res = await window.FlowApi.aiGenerateWorkflow({
            prompt,
            category: draftState?.category || ""
          });
          data = res.data;
          pendingAiDraft = data.workflow;
        }

        const validation = data.validation || { valid: true, errors: [], warnings: [] };
        const steps = pendingAiDraft?.steps || [];
        const fields = pendingAiDraft?.form?.fields || [];
        const summaryText = (data.changesSummary || []).join(" • ") || pendingAiDraft?.description || data.notice || "";
        resultEl.innerHTML = `
          <div class="border rounded p-3 bg-light">
            <div class="d-flex justify-content-between align-items-center mb-2">
              <strong>${escapeHtml(pendingAiDraft?.name || "AI Draft")}</strong>
              <span class="ff-badge ${data.mockMode ? "ff-badge-warning" : "ff-badge-blue"}">
                ${escapeHtml(data.mockMode ? "Mock Dev Mode" : `${data.provider || "AI"} • ${data.model || ""}`)}
              </span>
            </div>
            <p class="small text-secondary mb-2">${escapeHtml(summaryText)}</p>
            <div class="small mb-2">
              <strong>${steps.length}</strong> step(s) • <strong>${fields.length}</strong> form field(s) •
              Validation: <strong class="${validation.valid ? "text-success" : "text-danger"}">${validation.valid ? "Valid" : "Has Errors"}</strong>
            </div>
            ${
              (validation.errors || []).length
                ? `<ul class="small text-danger mb-1">${validation.errors.map((e) => `<li>${escapeHtml(e)}</li>`).join("")}</ul>`
                : ""
            }
          </div>
        `;
        resultEl.classList.remove("d-none");
        applyBtn?.classList.toggle("d-none", !pendingAiDraft);
      } catch (err) {
        alertEl.textContent = err.message || "AI generation failed.";
        alertEl.classList.remove("d-none");
      } finally {
        runBtn.disabled = false;
        runBtn.textContent = "Run AI Copilot";
      }
    });

    document.getElementById("ff-ai-apply-btn")?.addEventListener("click", () => {
      if (!pendingAiDraft || !isEditable) return;
      draftState = {
        name: pendingAiDraft.name || draftState.name,
        code: pendingAiDraft.code || draftState.code,
        description: pendingAiDraft.description ?? draftState.description,
        category: pendingAiDraft.category ?? draftState.category,
        slaConfig: pendingAiDraft.slaConfig ? { ...pendingAiDraft.slaConfig } : draftState.slaConfig,
        form: pendingAiDraft.form
          ? {
              title: pendingAiDraft.form.title || "Request Details",
              description: pendingAiDraft.form.description || "",
              fields: (pendingAiDraft.form.fields || []).map((f) => ({
                ...f,
                options: [...(f.options || [])],
                validation: f.validation ? { ...f.validation } : null
              }))
            }
          : draftState.form,
        steps: (pendingAiDraft.steps || []).map((s) => ({ ...s })),
        transitions: (pendingAiDraft.transitions || []).map((t) => ({
          ...t,
          conditionGroup: t.conditionGroup
            ? { logic: t.conditionGroup.logic, rules: (t.conditionGroup.rules || []).map((r) => ({ ...r })) }
            : null
        }))
      };
      selectedStepKey = draftState.steps[0]?.stepKey || null;
      setDirty(true);
      updateHeader();
      renderFlowCanvas();
      renderStepInspector();
      renderFormBuilder();
      renderSettingsTab();
      aiModal?.hide();
      window.FlowUI.toast("Applied AI draft to builder. Review, Save Draft, and Publish manually.", "success");
    });

    document.getElementById("ff-ai-explain-btn")?.addEventListener("click", async () => {
      if (!aiModal) return;
      document.getElementById("ff-ai-modal-title").textContent = "✨ AI Workflow Explanation";
      document.getElementById("ff-ai-modal-controls")?.classList.add("d-none");
      document.getElementById("ff-ai-apply-btn")?.classList.add("d-none");
      const alertEl = document.getElementById("ff-ai-modal-alert");
      const resultEl = document.getElementById("ff-ai-modal-result");
      alertEl.classList.add("d-none");
      resultEl.classList.remove("d-none");
      resultEl.innerHTML = '<div class="text-muted small py-3">Analyzing workflow configuration...</div>';
      aiModal.show();

      try {
        const res = await window.FlowApi.aiExplainWorkflow({
          workflowId,
          draft: draftState
        });
        const d = res.data;
        resultEl.innerHTML = `
          <div class="d-flex justify-content-between align-items-center mb-2">
            <span class="fw-bold">${escapeHtml(d.workflowName || draftState?.name || "Workflow")}</span>
            <span class="ff-badge ${d.mockMode ? "ff-badge-warning" : "ff-badge-blue"}">
              ${escapeHtml(d.mockMode ? "Mock Dev Mode" : `${d.provider || "AI"} • ${d.model || ""}`)}
            </span>
          </div>
          <div class="small mb-0" style="white-space: pre-wrap;">${escapeHtml(d.explanation || "")}</div>
        `;
      } catch (err) {
        resultEl.classList.add("d-none");
        alertEl.textContent = err.message || "Could not explain workflow.";
        alertEl.classList.remove("d-none");
      }
    });

    document.getElementById("ff-publish-btn")?.addEventListener("click", () => {
      window.FlowUI.confirmAction({
        title: `Publish "${draftState.name}"?`,
        message:
          "Publishing validates the entire workflow and creates an immutable published version snapshot.",
        confirmLabel: "Validate & Publish",
        confirmClass: "ff-btn-primary",
        onConfirm: async (modal) => {
          modal.hide();
          if (isDirty) {
            const saved = await saveDraft(false);
            if (!saved) return;
          }
          try {
            const res = await window.FlowApi.publishWorkflow(workflowId);
            hydrateFromWorkflow(res.data);
            setDirty(false);
            renderValidationPanel({ valid: true, errors: [], warnings: [] });
            window.FlowUI.toast(`Published version v${res.data.publishedVersionNumber}!`, "success");
          } catch (err) {
            if (err.data) {
              renderValidationPanel(err.data);
            }
            window.FlowUI.toast(err.message || "Publish failed.", "danger");
          }
        }
      });
    });

    // Form header & workflow settings bindings
    document.getElementById("ff-form-title")?.addEventListener("input", (e) => {
      draftState.form.title = e.target.value;
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("ff-form-desc")?.addEventListener("input", (e) => {
      draftState.form.description = e.target.value;
      setDirty(true);
      renderLiveFormPreview();
    });
    document.getElementById("wf-name")?.addEventListener("input", (e) => {
      draftState.name = e.target.value;
      setDirty(true);
      updateHeader();
    });
    document.getElementById("wf-code")?.addEventListener("input", (e) => {
      draftState.code = e.target.value.trim().toUpperCase();
      setDirty(true);
    });
    document.getElementById("wf-category")?.addEventListener("input", (e) => {
      draftState.category = e.target.value;
      setDirty(true);
    });
    document.getElementById("wf-description")?.addEventListener("input", (e) => {
      draftState.description = e.target.value;
      setDirty(true);
    });
    document.getElementById("wf-sla-target")?.addEventListener("input", (e) => {
      draftState.slaConfig = draftState.slaConfig || {};
      draftState.slaConfig.defaultTargetHours = e.target.value ? Number(e.target.value) : null;
      setDirty(true);
    });
    document.getElementById("wf-sla-reminder")?.addEventListener("input", (e) => {
      draftState.slaConfig = draftState.slaConfig || {};
      draftState.slaConfig.reminderBeforeHours = e.target.value ? Number(e.target.value) : null;
      setDirty(true);
    });
    document.getElementById("wf-sla-escalation")?.addEventListener("change", (e) => {
      draftState.slaConfig = draftState.slaConfig || {};
      draftState.slaConfig.escalationEnabled = e.target.checked;
      setDirty(true);
    });
  }

  initPage();
});
