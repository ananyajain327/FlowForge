/**
 * FlowForge Department Management Page (Phase 4)
 */
document.addEventListener("DOMContentLoaded", () => {
  let state = {
    search: "",
    status: "",
    sortBy: "name",
    sortDir: "asc",
    page: 0,
    size: 10
  };

  let currentUser = null;
  let isAdmin = false;
  let isManager = false;
  let orgUsers = [];
  let searchDebounce = null;

  window.FlowShell.init({
    activeId: "departments",
    pageTitle: "Departments",
    onSearch: (val) => {
      const localInput = document.getElementById("ff-dept-search");
      if (localInput) localInput.value = val;
      scheduleSearch(val);
    }
  });

  const { escapeHtml, statusBadge, renderEmptyState, renderPagination, formatDate } = window.FlowUI;

  function showAlert(message) {
    const el = document.getElementById("ff-dept-alert");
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
      loadDepartments();
    }, 250);
  }

  function renderLoading() {
    const tbody = document.getElementById("ff-dept-tbody");
    const emptyEl = document.getElementById("ff-dept-empty");
    const wrapEl = document.getElementById("ff-dept-table-wrap");
    if (!tbody) return;
    emptyEl?.classList.add("d-none");
    wrapEl?.classList.remove("d-none");
    tbody.innerHTML = Array.from({ length: 4 })
      .map(
        () => `
      <tr>
        <td><div class="ff-skeleton" style="height: 16px; width: 150px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 200px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 130px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 60px;"></div></td>
        <td><div class="ff-skeleton" style="height: 22px; width: 75px; border-radius: 999px;"></div></td>
        <td><div class="ff-skeleton" style="height: 28px; width: 130px;"></div></td>
      </tr>
    `
      )
      .join("");
  }

  async function ensureOrgUsersLoaded() {
    if (!isAdmin || orgUsers.length > 0) return;
    try {
      const res = await window.FlowApi.listUsers({ status: "ACTIVE", page: 0, size: 100 });
      orgUsers = res.data?.items || [];
    } catch {
      orgUsers = [];
    }
  }

  function buildManagerOptions(selectedId) {
    const options = ['<option value="">Unassigned</option>'];
    orgUsers.forEach((u) => {
      const selected = selectedId && u.id === selectedId ? "selected" : "";
      options.push(
        `<option value="${escapeHtml(u.id)}" ${selected}>${escapeHtml(u.fullName)} (${escapeHtml(u.email)})</option>`
      );
    });
    return options.join("");
  }

  function openDepartmentFormModal(existingDept = null) {
    const isEdit = Boolean(existingDept);
    const canAssignManager = isAdmin;

    window.FlowUI.openModal({
      title: isEdit ? `Edit Department — ${existingDept.name}` : "Create Department",
      bodyHtml: `
        <form id="ff-dept-modal-form" novalidate>
          <div class="mb-3">
            <label for="dept-name" class="ff-form-label">Department Name</label>
            <input type="text" id="dept-name" class="form-control ff-form-control" value="${escapeHtml(existingDept?.name || "")}" minlength="2" maxlength="120" required>
            <div class="invalid-feedback">Department name must be 2–120 characters.</div>
          </div>
          <div class="mb-3">
            <label for="dept-code" class="ff-form-label">Department Code ${isEdit ? "" : "(Optional — auto-generated if blank)"}</label>
            <input type="text" id="dept-code" class="form-control ff-form-control text-uppercase" value="${escapeHtml(existingDept?.code || "")}" pattern="^[A-Za-z0-9_-]+$" maxlength="50" placeholder="e.g. CSE or FIN_OPS">
            <div class="invalid-feedback">Use letters, numbers, hyphens, or underscores only.</div>
          </div>
          <div class="mb-3">
            <label for="dept-desc" class="ff-form-label">Description</label>
            <textarea id="dept-desc" class="form-control ff-form-control" rows="2" maxlength="500">${escapeHtml(existingDept?.description || "")}</textarea>
          </div>
          ${
            canAssignManager
              ? `
            <div class="mb-0">
              <label for="dept-manager" class="ff-form-label">Department Manager (Optional)</label>
              <select id="dept-manager" class="form-select ff-form-select">
                ${buildManagerOptions(existingDept?.managerUserId)}
              </select>
            </div>
          `
              : `<p class="small text-muted mb-0">Department manager assignment is restricted to organization administrators.</p>`
          }
        </form>
      `,
      confirmLabel: isEdit ? "Save Changes" : "Create Department",
      onConfirm: async (modal) => {
        const form = document.getElementById("ff-dept-modal-form");
        form.classList.add("was-validated");
        if (!form.checkValidity()) return;

        const codeVal = document.getElementById("dept-code").value.trim().toUpperCase();
        const payload = {
          name: document.getElementById("dept-name").value.trim(),
          code: codeVal || null,
          description: document.getElementById("dept-desc").value.trim() || null,
          managerUserId: canAssignManager
            ? document.getElementById("dept-manager").value || null
            : existingDept?.managerUserId || null
        };

        try {
          if (isEdit) {
            await window.FlowApi.updateDepartment(existingDept.id, payload);
            window.FlowUI.toast("Department updated successfully.", "success");
          } else {
            await window.FlowApi.createDepartment(payload);
            window.FlowUI.toast("Department created successfully.", "success");
          }
          modal.hide();
          await loadDepartments();
        } catch (err) {
          const msg = err.fieldErrors ? Object.values(err.fieldErrors).join(" ") : err.message;
          window.FlowUI.toast(msg || "Could not save department.", "danger");
        }
      }
    });
  }

  async function openDepartmentDetailsModal(deptId) {
    try {
      const [deptRes, statsRes] = await Promise.all([
        window.FlowApi.getDepartment(deptId),
        window.FlowApi.getDepartmentStats(deptId)
      ]);
      const dept = deptRes.data;
      const stats = statsRes.data;

      let usersHtml = `<div class="small text-muted">Department member directory is visible to ADMIN and permitted MANAGER users.</div>`;
      if (isAdmin || (isManager && (dept.managerUserId === currentUser?.id || dept.id === currentUser?.departmentId))) {
        try {
          const usersRes = await window.FlowApi.getDepartmentUsers(deptId);
          const members = usersRes.data || [];
          usersHtml =
            members.length === 0
              ? `<div class="small text-muted">No users currently assigned to this department.</div>`
              : `
                <ul class="list-group list-group-flush">
                  ${members
                    .map(
                      (u) => `
                    <li class="list-group-item px-0 d-flex justify-content-between align-items-center">
                      <div>
                        <div class="fw-semibold small">${escapeHtml(u.fullName)}</div>
                        <div class="text-muted" style="font-size: 0.78rem;">${escapeHtml(u.email)}</div>
                      </div>
                      <div class="d-flex align-items-center gap-1">
                        ${(u.roles || []).map((r) => `<span class="ff-badge ff-badge-teal">${escapeHtml(r)}</span>`).join("")}
                        ${statusBadge(u.active ? "ACTIVE" : "INACTIVE")}
                      </div>
                    </li>
                  `
                    )
                    .join("")}
                </ul>
              `;
        } catch {
          usersHtml = `<div class="small text-muted">Unable to load members for this department.</div>`;
        }
      }

      window.FlowUI.openModal({
        title: `${dept.name} (${dept.code})`,
        bodyHtml: `
          <div class="d-flex justify-content-between align-items-center mb-3">
            ${statusBadge(dept.status)}
            <span class="small text-muted">Updated ${escapeHtml(formatDate(dept.updatedAt))}</span>
          </div>
          <p class="small text-secondary">${escapeHtml(dept.description || "No description provided.")}</p>
          <div class="row g-2 mb-3">
            <div class="col-4">
              <div class="p-2 rounded border bg-light text-center">
                <div class="text-muted" style="font-size: 0.72rem;">Total Users</div>
                <div class="fw-bold fs-5">${escapeHtml(stats.totalUsers)}</div>
              </div>
            </div>
            <div class="col-4">
              <div class="p-2 rounded border bg-light text-center">
                <div class="text-muted" style="font-size: 0.72rem;">Active</div>
                <div class="fw-bold fs-5 text-success">${escapeHtml(stats.activeUsers)}</div>
              </div>
            </div>
            <div class="col-4">
              <div class="p-2 rounded border bg-light text-center">
                <div class="text-muted" style="font-size: 0.72rem;">Inactive</div>
                <div class="fw-bold fs-5 text-secondary">${escapeHtml(stats.inactiveUsers)}</div>
              </div>
            </div>
          </div>
          <div class="small mb-3">
            <strong>Manager:</strong> ${escapeHtml(dept.managerName ? `${dept.managerName} (${dept.managerEmail})` : "Unassigned")}
          </div>
          <hr>
          <h6 class="fw-bold small text-uppercase text-muted mb-2">Department Members</h6>
          ${usersHtml}
        `
      });
    } catch (err) {
      window.FlowUI.toast(err.message || "Could not load department details.", "danger");
    }
  }

  function renderDepartments(pageData) {
    const tbody = document.getElementById("ff-dept-tbody");
    const emptyEl = document.getElementById("ff-dept-empty");
    const wrapEl = document.getElementById("ff-dept-table-wrap");
    const pagEl = document.getElementById("ff-dept-pagination");
    if (!tbody || !emptyEl || !wrapEl) return;

    const items = pageData?.items || [];
    if (items.length === 0) {
      wrapEl.classList.add("d-none");
      emptyEl.classList.remove("d-none");
      emptyEl.innerHTML = renderEmptyState({
        title: "No departments found",
        description:
          state.search || state.status
            ? "No departments match your current search or status filter."
            : "Create your first department to organize users and route approvals.",
        actionHtml: isAdmin
          ? `<button type="button" class="ff-btn ff-btn-primary ff-btn-sm" id="ff-empty-create-dept">+ Create Department</button>`
          : ""
      });
      document.getElementById("ff-empty-create-dept")?.addEventListener("click", async () => {
        await ensureOrgUsersLoaded();
        openDepartmentFormModal(null);
      });
      if (pagEl) pagEl.innerHTML = "";
      return;
    }

    emptyEl.classList.add("d-none");
    wrapEl.classList.remove("d-none");

    tbody.innerHTML = items
      .map((dept) => {
        const canEdit = isAdmin || (isManager && dept.managerUserId === currentUser?.id);
        const nextStatus = dept.status === "ACTIVE" ? "INACTIVE" : "ACTIVE";
        const statusBtnLabel = dept.status === "ACTIVE" ? "Deactivate" : "Activate";

        return `
        <tr>
          <td>
            <div class="fw-semibold">${escapeHtml(dept.name)}</div>
            <div class="text-muted small">${escapeHtml(dept.code)}</div>
          </td>
          <td class="small text-secondary">${escapeHtml(dept.description || "—")}</td>
          <td>
            ${
              dept.managerName
                ? `<div class="small fw-semibold">${escapeHtml(dept.managerName)}</div><div class="text-muted" style="font-size: 0.75rem;">${escapeHtml(dept.managerEmail)}</div>`
                : `<span class="small text-muted">Unassigned</span>`
            }
          </td>
          <td class="fw-semibold">${escapeHtml(dept.userCount)}</td>
          <td>${statusBadge(dept.status)}</td>
          <td>
            <div class="d-flex flex-wrap gap-1">
              <button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-dept-view" data-id="${escapeHtml(dept.id)}">View</button>
              ${
                canEdit
                  ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-dept-edit" data-id="${escapeHtml(dept.id)}">Edit</button>`
                  : ""
              }
              ${
                isAdmin
                  ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-dept-toggle" data-id="${escapeHtml(dept.id)}" data-name="${escapeHtml(dept.name)}" data-next="${nextStatus}">${statusBtnLabel}</button>`
                  : ""
              }
            </div>
          </td>
        </tr>
      `;
      })
      .join("");

    tbody.querySelectorAll(".ff-dept-view").forEach((btn) => {
      btn.addEventListener("click", () => openDepartmentDetailsModal(btn.dataset.id));
    });

    tbody.querySelectorAll(".ff-dept-edit").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const target = items.find((d) => d.id === btn.dataset.id);
        if (!target) return;
        await ensureOrgUsersLoaded();
        openDepartmentFormModal(target);
      });
    });

    tbody.querySelectorAll(".ff-dept-toggle").forEach((btn) => {
      btn.addEventListener("click", () => {
        const deptId = btn.dataset.id;
        const deptName = btn.dataset.name;
        const nextStatus = btn.dataset.next;
        const actionWord = nextStatus === "INACTIVE" ? "Deactivate" : "Activate";

        window.FlowUI.confirmAction({
          title: `${actionWord} Department?`,
          message:
            nextStatus === "INACTIVE"
              ? `Deactivating "${deptName}" prevents assigning new users or invitations to it until reactivated.`
              : `Reactivating "${deptName}" allows assigning users and invitations to it again.`,
          confirmLabel: actionWord,
          confirmClass: nextStatus === "INACTIVE" ? "ff-btn-danger" : "ff-btn-primary",
          onConfirm: async (modal) => {
            try {
              await window.FlowApi.updateDepartmentStatus(deptId, nextStatus);
              modal.hide();
              window.FlowUI.toast(`Department ${actionWord.toLowerCase()}d.`, "success");
              await loadDepartments();
            } catch (err) {
              window.FlowUI.toast(err.message || "Could not update department status.", "danger");
            }
          }
        });
      });
    });

    renderPagination(pagEl, pageData, (nextPage) => {
      state.page = nextPage;
      loadDepartments();
    });
  }

  async function loadDepartments() {
    showAlert("");
    renderLoading();
    try {
      const res = await window.FlowApi.listDepartments({
        search: state.search,
        status: state.status,
        sortBy: state.sortBy,
        sortDir: state.sortDir,
        page: state.page,
        size: state.size
      });
      renderDepartments(res.data);
    } catch (err) {
      showAlert(err.message || "Failed to load departments.");
    }
  }

  async function initPage() {
    try {
      const meRes = await window.FlowApi.getCurrentUser();
      currentUser = meRes.data;
      window.FlowAuth.setUser(currentUser);
      isAdmin = Boolean(currentUser?.roles?.includes("ADMIN"));
      isManager = Boolean(currentUser?.roles?.includes("MANAGER"));

      if (isAdmin) {
        document.getElementById("ff-new-dept-btn")?.classList.remove("d-none");
      }
    } catch {
      // handled in loadDepartments / FlowApi
    }

    document.getElementById("ff-new-dept-btn")?.addEventListener("click", async () => {
      await ensureOrgUsersLoaded();
      openDepartmentFormModal(null);
    });

    document.getElementById("ff-dept-search")?.addEventListener("input", (e) => {
      scheduleSearch(e.target.value);
    });

    document.getElementById("ff-dept-status")?.addEventListener("change", (e) => {
      state.status = e.target.value;
      state.page = 0;
      loadDepartments();
    });

    document.getElementById("ff-dept-sort")?.addEventListener("change", (e) => {
      const [sortBy, sortDir] = e.target.value.split(":");
      state.sortBy = sortBy;
      state.sortDir = sortDir;
      state.page = 0;
      loadDepartments();
    });

    await loadDepartments();
  }

  initPage();
});
