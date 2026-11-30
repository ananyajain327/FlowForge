/**
 * FlowForge User Management Page (Phase 4)
 */
document.addEventListener("DOMContentLoaded", () => {
  const ALL_ROLES = ["ADMIN", "MANAGER", "APPROVER", "REQUESTER"];

  let state = {
    search: "",
    role: "",
    departmentId: "",
    status: "",
    page: 0,
    size: 10
  };

  let currentUser = null;
  let isAdmin = false;
  let isManager = false;
  let departments = [];
  let searchDebounce = null;

  window.FlowShell.init({
    activeId: "users",
    pageTitle: "Users",
    onSearch: (val) => {
      const localInput = document.getElementById("ff-user-search");
      if (localInput) localInput.value = val;
      scheduleSearch(val);
    }
  });

  const { escapeHtml, statusBadge, renderEmptyState, renderPagination, formatDate } = window.FlowUI;

  function showAlert(message) {
    const el = document.getElementById("ff-users-alert");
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
      loadUsers();
    }, 250);
  }

  function renderLoading() {
    const tbody = document.getElementById("ff-users-tbody");
    const emptyEl = document.getElementById("ff-users-empty");
    const wrapEl = document.getElementById("ff-users-table-wrap");
    if (!tbody) return;
    emptyEl?.classList.add("d-none");
    wrapEl?.classList.remove("d-none");
    tbody.innerHTML = Array.from({ length: 4 })
      .map(
        () => `
      <tr>
        <td><div class="ff-skeleton" style="height: 16px; width: 170px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 120px;"></div></td>
        <td><div class="ff-skeleton" style="height: 22px; width: 110px; border-radius: 999px;"></div></td>
        <td><div class="ff-skeleton" style="height: 22px; width: 70px; border-radius: 999px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 100px;"></div></td>
        <td><div class="ff-skeleton" style="height: 28px; width: 170px;"></div></td>
      </tr>
    `
      )
      .join("");
  }

  function buildDepartmentOptions(selectedId, includeAllOption = false) {
    const options = [
      includeAllOption
        ? '<option value="">All Departments</option>'
        : '<option value="">Unassigned</option>'
    ];
    departments.forEach((dept) => {
      const selected = selectedId && dept.id === selectedId ? "selected" : "";
      options.push(
        `<option value="${escapeHtml(dept.id)}" ${selected}>${escapeHtml(dept.name)} (${escapeHtml(dept.code)})</option>`
      );
    });
    return options.join("");
  }

  async function openViewUserModal(userId) {
    try {
      const res = await window.FlowApi.getUser(userId);
      const u = res.data;
      window.FlowUI.openModal({
        title: `${u.fullName} — User Profile`,
        bodyHtml: `
          <div class="d-flex justify-content-between align-items-center mb-3">
            <div>${(u.roles || []).map((r) => `<span class="ff-badge ff-badge-teal me-1">${escapeHtml(r)}</span>`).join("")}</div>
            ${statusBadge(u.active ? "ACTIVE" : "INACTIVE")}
          </div>
          <dl class="row small mb-0">
            <dt class="col-4 text-muted">Email</dt><dd class="col-8">${escapeHtml(u.email)}</dd>
            <dt class="col-4 text-muted">Organization</dt><dd class="col-8">${escapeHtml(u.organizationName)}</dd>
            <dt class="col-4 text-muted">Department</dt><dd class="col-8">${escapeHtml(u.departmentName || "Unassigned")}</dd>
            <dt class="col-4 text-muted">Created</dt><dd class="col-8">${escapeHtml(formatDate(u.createdAt))}</dd>
            <dt class="col-4 text-muted">Updated</dt><dd class="col-8">${escapeHtml(formatDate(u.updatedAt))}</dd>
          </dl>
        `
      });
    } catch (err) {
      window.FlowUI.toast(err.message || "Could not load user profile.", "danger");
    }
  }

  function openEditUserModal(user) {
    window.FlowUI.openModal({
      title: `Edit User — ${user.fullName}`,
      bodyHtml: `
        <form id="ff-edit-user-form" novalidate>
          <div class="mb-3">
            <label for="edit-user-name" class="ff-form-label">Full Name</label>
            <input type="text" id="edit-user-name" class="form-control ff-form-control" value="${escapeHtml(user.fullName)}" minlength="2" maxlength="150" required>
            <div class="invalid-feedback">Full name must be 2–150 characters.</div>
          </div>
          <div class="mb-0">
            <label for="edit-user-dept" class="ff-form-label">Department</label>
            <select id="edit-user-dept" class="form-select ff-form-select">
              ${buildDepartmentOptions(user.departmentId, false)}
            </select>
          </div>
        </form>
      `,
      confirmLabel: "Save Profile",
      onConfirm: async (modal) => {
        const form = document.getElementById("ff-edit-user-form");
        form.classList.add("was-validated");
        if (!form.checkValidity()) return;

        const fullName = document.getElementById("edit-user-name").value.trim();
        const deptVal = document.getElementById("edit-user-dept").value || null;
        try {
          await window.FlowApi.updateUser(user.id, { fullName });
          if ((deptVal || null) !== (user.departmentId || null)) {
            await window.FlowApi.assignUserDepartment(user.id, deptVal);
          }
          modal.hide();
          window.FlowUI.toast("User updated successfully.", "success");
          await loadUsers();
        } catch (err) {
          window.FlowUI.toast(err.message || "Could not update user.", "danger");
        }
      }
    });
  }

  function openRolesModal(user) {
    if (user.id === currentUser?.id) {
      window.FlowUI.toast("You cannot modify your own assigned roles.", "warning");
      return;
    }

    const currentRoles = new Set(user.roles || []);
    window.FlowUI.openModal({
      title: `Assign Roles — ${user.fullName}`,
      bodyHtml: `
        <form id="ff-roles-form">
          <p class="small text-secondary mb-3">Select one or more RBAC roles for <strong>${escapeHtml(user.email)}</strong>:</p>
          <div class="d-flex flex-column gap-2">
            ${ALL_ROLES.map(
              (role) => `
              <label class="form-check border rounded p-2 px-3 d-flex align-items-center gap-2">
                <input class="form-check-input m-0 ff-role-checkbox" type="checkbox" value="${role}" ${currentRoles.has(role) ? "checked" : ""}>
                <span class="fw-semibold small">${role}</span>
              </label>
            `
            ).join("")}
          </div>
        </form>
      `,
      confirmLabel: "Update Roles",
      confirmClass: "ff-btn-primary",
      onConfirm: async (modal) => {
        const selected = Array.from(document.querySelectorAll(".ff-role-checkbox:checked")).map(
          (cb) => cb.value
        );
        if (selected.length === 0) {
          window.FlowUI.toast("At least one role must be selected.", "warning");
          return;
        }
        try {
          await window.FlowApi.updateUserRoles(user.id, selected);
          modal.hide();
          window.FlowUI.toast("User roles updated.", "success");
          await loadUsers();
        } catch (err) {
          window.FlowUI.toast(err.message || "Could not update roles.", "danger");
        }
      }
    });
  }

  function renderUsers(pageData) {
    const tbody = document.getElementById("ff-users-tbody");
    const emptyEl = document.getElementById("ff-users-empty");
    const wrapEl = document.getElementById("ff-users-table-wrap");
    const pagEl = document.getElementById("ff-users-pagination");
    if (!tbody || !emptyEl || !wrapEl) return;

    const items = pageData?.items || [];
    if (items.length === 0) {
      wrapEl.classList.add("d-none");
      emptyEl.classList.remove("d-none");
      emptyEl.innerHTML = renderEmptyState({
        title: "No users found",
        description: "Adjust your search or role/department/status filters to locate organization members."
      });
      if (pagEl) pagEl.innerHTML = "";
      return;
    }

    emptyEl.classList.add("d-none");
    wrapEl.classList.remove("d-none");

    tbody.innerHTML = items
      .map((u) => {
        const isSelf = u.id === currentUser?.id;
        const nextActive = !u.active;
        const statusBtnLabel = u.active ? "Deactivate" : "Activate";

        return `
        <tr>
          <td>
            <div class="fw-semibold">${escapeHtml(u.fullName)} ${isSelf ? '<span class="ff-badge ff-badge-blue">You</span>' : ""}</div>
            <div class="text-muted small">${escapeHtml(u.email)}</div>
          </td>
          <td class="small">${escapeHtml(u.departmentName || "Unassigned")}</td>
          <td>
            <div class="d-flex flex-wrap gap-1">
              ${(u.roles || []).map((r) => `<span class="ff-badge ff-badge-teal">${escapeHtml(r)}</span>`).join("")}
            </div>
          </td>
          <td>${statusBadge(u.active ? "ACTIVE" : "INACTIVE")}</td>
          <td class="small text-secondary text-nowrap">${escapeHtml(formatDate(u.createdAt))}</td>
          <td>
            <div class="d-flex flex-wrap gap-1">
              <button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-user-view" data-id="${escapeHtml(u.id)}">View</button>
              ${
                isAdmin
                  ? `
                <button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-user-edit" data-id="${escapeHtml(u.id)}">Edit</button>
                <button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-user-roles" data-id="${escapeHtml(u.id)}" ${isSelf ? 'disabled title="Cannot modify your own roles"' : ""}>Roles</button>
                <button type="button" class="ff-btn ff-btn-outline ff-btn-sm ff-user-toggle" data-id="${escapeHtml(u.id)}" data-name="${escapeHtml(u.fullName)}" data-next="${nextActive}" ${isSelf && u.active ? 'disabled title="Cannot deactivate your own account"' : ""}>${statusBtnLabel}</button>
              `
                  : ""
              }
            </div>
          </td>
        </tr>
      `;
      })
      .join("");

    tbody.querySelectorAll(".ff-user-view").forEach((btn) => {
      btn.addEventListener("click", () => openViewUserModal(btn.dataset.id));
    });

    tbody.querySelectorAll(".ff-user-edit").forEach((btn) => {
      btn.addEventListener("click", () => {
        const user = items.find((u) => u.id === btn.dataset.id);
        if (user) openEditUserModal(user);
      });
    });

    tbody.querySelectorAll(".ff-user-roles").forEach((btn) => {
      btn.addEventListener("click", () => {
        const user = items.find((u) => u.id === btn.dataset.id);
        if (user) openRolesModal(user);
      });
    });

    tbody.querySelectorAll(".ff-user-toggle").forEach((btn) => {
      btn.addEventListener("click", () => {
        const userId = btn.dataset.id;
        const userName = btn.dataset.name;
        const nextActive = btn.dataset.next === "true";
        const word = nextActive ? "Activate" : "Deactivate";

        window.FlowUI.confirmAction({
          title: `${word} User Account?`,
          message: nextActive
            ? `Reactivate ${userName}'s access to the organization?`
            : `Deactivating ${userName} immediately prevents them from signing in or calling APIs.`,
          confirmLabel: word,
          confirmClass: nextActive ? "ff-btn-primary" : "ff-btn-danger",
          onConfirm: async (modal) => {
            try {
              await window.FlowApi.updateUserStatus(userId, nextActive);
              modal.hide();
              window.FlowUI.toast(`User ${word.toLowerCase()}d.`, "success");
              await loadUsers();
            } catch (err) {
              window.FlowUI.toast(err.message || "Could not update user status.", "danger");
            }
          }
        });
      });
    });

    renderPagination(pagEl, pageData, (nextPage) => {
      state.page = nextPage;
      loadUsers();
    });
  }

  async function loadUsers() {
    showAlert("");
    renderLoading();
    try {
      const res = await window.FlowApi.listUsers({
        search: state.search,
        role: state.role,
        departmentId: state.departmentId,
        status: state.status,
        page: state.page,
        size: state.size
      });
      renderUsers(res.data);
    } catch (err) {
      showAlert(err.message || "Failed to load users.");
    }
  }

  async function initPage() {
    try {
      const meRes = await window.FlowApi.getCurrentUser();
      currentUser = meRes.data;
      window.FlowAuth.setUser(currentUser);
      isAdmin = Boolean(currentUser?.roles?.includes("ADMIN"));
      isManager = Boolean(currentUser?.roles?.includes("MANAGER"));

      if (!isAdmin && !isManager) {
        document.getElementById("ff-users-card")?.classList.add("d-none");
        const forbiddenEl = document.getElementById("ff-users-forbidden");
        if (forbiddenEl) {
          forbiddenEl.classList.remove("d-none");
          forbiddenEl.innerHTML = renderEmptyState({
            title: "Administrator or Manager Access Required",
            description:
              "User directory management is restricted to ADMIN and permitted MANAGER accounts. Use My Profile to inspect or update your own details.",
            actionHtml: `<a href="profile.html" class="ff-btn ff-btn-primary ff-btn-sm">Open My Profile</a>`
          });
        }
        return;
      }

      if (isAdmin) {
        document.getElementById("ff-users-invite-link")?.classList.remove("d-none");
      } else {
        document.getElementById("ff-users-subtitle").textContent =
          "Manager scope: showing members within your permitted departments.";
      }

      const deptRes = await window.FlowApi.listDepartments({ status: "ACTIVE", page: 0, size: 100 });
      departments = deptRes.data?.items || [];
      const deptSelect = document.getElementById("ff-user-dept");
      if (deptSelect) {
        deptSelect.innerHTML = buildDepartmentOptions("", true);
      }
    } catch (err) {
      showAlert(err.message || "Failed to initialize user directory.");
      return;
    }

    document.getElementById("ff-user-search")?.addEventListener("input", (e) => {
      scheduleSearch(e.target.value);
    });
    document.getElementById("ff-user-role")?.addEventListener("change", (e) => {
      state.role = e.target.value;
      state.page = 0;
      loadUsers();
    });
    document.getElementById("ff-user-dept")?.addEventListener("change", (e) => {
      state.departmentId = e.target.value;
      state.page = 0;
      loadUsers();
    });
    document.getElementById("ff-user-status")?.addEventListener("change", (e) => {
      state.status = e.target.value;
      state.page = 0;
      loadUsers();
    });

    await loadUsers();
  }

  initPage();
});
