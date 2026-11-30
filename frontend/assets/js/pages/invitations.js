/**
 * FlowForge Organization Invitations Page (Phase 4)
 */
document.addEventListener("DOMContentLoaded", () => {
  const INVITABLE_ROLES = ["REQUESTER", "APPROVER", "MANAGER"];

  let state = {
    search: "",
    status: "",
    page: 0,
    size: 10
  };

  let departments = [];
  let searchDebounce = null;

  window.FlowShell.init({
    activeId: "invitations",
    pageTitle: "Invitations",
    onSearch: (val) => {
      const localInput = document.getElementById("ff-invite-search");
      if (localInput) localInput.value = val;
      scheduleSearch(val);
    }
  });

  const { escapeHtml, statusBadge, renderEmptyState, renderPagination, formatDate } = window.FlowUI;

  function showAlert(message) {
    const el = document.getElementById("ff-invite-alert");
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
      loadInvitations();
    }, 250);
  }

  function renderLoading() {
    const tbody = document.getElementById("ff-invite-tbody");
    const emptyEl = document.getElementById("ff-invite-empty");
    const wrapEl = document.getElementById("ff-invite-table-wrap");
    if (!tbody) return;
    emptyEl?.classList.add("d-none");
    wrapEl?.classList.remove("d-none");
    tbody.innerHTML = Array.from({ length: 4 })
      .map(
        () => `
      <tr>
        <td><div class="ff-skeleton" style="height: 16px; width: 175px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 110px;"></div></td>
        <td><div class="ff-skeleton" style="height: 22px; width: 85px; border-radius: 999px;"></div></td>
        <td><div class="ff-skeleton" style="height: 22px; width: 75px; border-radius: 999px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 110px;"></div></td>
        <td><div class="ff-skeleton" style="height: 16px; width: 115px;"></div></td>
        <td><div class="ff-skeleton" style="height: 28px; width: 70px;"></div></td>
      </tr>
    `
      )
      .join("");
  }

  function showDevPreview(invitation) {
    if (!invitation?.devInvitationLink) return;
    const card = document.getElementById("ff-invite-dev-preview");
    if (!card) return;
    document.getElementById("ff-preview-email").textContent = invitation.email;
    document.getElementById("ff-preview-role").textContent = invitation.role;
    document.getElementById("ff-preview-link-input").value = invitation.devInvitationLink;
    document.getElementById("ff-open-invite-link-btn").href = invitation.devInvitationLink;
    document.getElementById("ff-preview-expires").textContent = formatDate(invitation.expiresAt);
    card.classList.remove("d-none");
  }

  function openInviteModal() {
    const deptOptions = [
      '<option value="">No Department (Unassigned)</option>',
      ...departments.map(
        (d) => `<option value="${escapeHtml(d.id)}">${escapeHtml(d.name)} (${escapeHtml(d.code)})</option>`
      )
    ].join("");

    const roleOptions = INVITABLE_ROLES.map(
      (r) => `<option value="${r}">${r}</option>`
    ).join("");

    window.FlowUI.openModal({
      title: "Invite User to Organization",
      bodyHtml: `
        <form id="ff-create-invite-form" novalidate>
          <div class="mb-3">
            <label for="invite-email" class="ff-form-label">Work Email</label>
            <input type="email" id="invite-email" class="form-control ff-form-control" placeholder="colleague@organization.edu" required maxlength="190">
            <div class="invalid-feedback">Please provide a valid email address.</div>
          </div>
          <div class="mb-3">
            <label for="invite-role" class="ff-form-label">Assigned Role</label>
            <select id="invite-role" class="form-select ff-form-select" required>
              ${roleOptions}
            </select>
            <div class="small text-muted mt-1">Invitations grant non-ADMIN roles by default. Promote to ADMIN via User Management when needed.</div>
          </div>
          <div class="mb-0">
            <label for="invite-dept" class="ff-form-label">Department (Optional)</label>
            <select id="invite-dept" class="form-select ff-form-select">
              ${deptOptions}
            </select>
          </div>
        </form>
      `,
      confirmLabel: "Create Invitation",
      onConfirm: async (modal) => {
        const form = document.getElementById("ff-create-invite-form");
        form.classList.add("was-validated");
        if (!form.checkValidity()) return;

        const payload = {
          email: document.getElementById("invite-email").value.trim(),
          role: document.getElementById("invite-role").value,
          departmentId: document.getElementById("invite-dept").value || null
        };

        try {
          const res = await window.FlowApi.createInvitation(payload);
          modal.hide();
          showDevPreview(res.data);
          window.FlowUI.toast("Invitation created (dev preview link generated).", "success");
          await loadInvitations();
        } catch (err) {
          const msg = err.fieldErrors ? Object.values(err.fieldErrors).join(" ") : err.message;
          window.FlowUI.toast(msg || "Could not create invitation.", "danger");
        }
      }
    });
  }

  function renderInvitations(pageData) {
    const tbody = document.getElementById("ff-invite-tbody");
    const emptyEl = document.getElementById("ff-invite-empty");
    const wrapEl = document.getElementById("ff-invite-table-wrap");
    const pagEl = document.getElementById("ff-invite-pagination");
    if (!tbody || !emptyEl || !wrapEl) return;

    const items = pageData?.items || [];
    if (items.length === 0) {
      wrapEl.classList.add("d-none");
      emptyEl.classList.remove("d-none");
      emptyEl.innerHTML = renderEmptyState({
        title: "No invitations found",
        description:
          state.search || state.status
            ? "No invitations match your search or status filter."
            : "Invite team members to join your organization with a secure one-time link.",
        actionHtml: `<button type="button" class="ff-btn ff-btn-primary ff-btn-sm" id="ff-empty-invite-btn">+ Invite User</button>`
      });
      document.getElementById("ff-empty-invite-btn")?.addEventListener("click", openInviteModal);
      if (pagEl) pagEl.innerHTML = "";
      return;
    }

    emptyEl.classList.add("d-none");
    wrapEl.classList.remove("d-none");

    tbody.innerHTML = items
      .map(
        (inv) => `
      <tr>
        <td class="fw-semibold">${escapeHtml(inv.email)}</td>
        <td class="small">${escapeHtml(inv.departmentName || "Unassigned")}</td>
        <td><span class="ff-badge ff-badge-teal">${escapeHtml(inv.role)}</span></td>
        <td>${statusBadge(inv.status)}</td>
        <td class="small text-secondary">${escapeHtml(inv.invitedByName)}</td>
        <td class="small text-secondary text-nowrap">${escapeHtml(formatDate(inv.expiresAt))}</td>
        <td>
          ${
            inv.status === "PENDING"
              ? `<button type="button" class="ff-btn ff-btn-outline ff-btn-sm text-danger ff-revoke-invite" data-id="${escapeHtml(inv.id)}" data-email="${escapeHtml(inv.email)}">Revoke</button>`
              : `<span class="small text-muted">—</span>`
          }
        </td>
      </tr>
    `
      )
      .join("");

    tbody.querySelectorAll(".ff-revoke-invite").forEach((btn) => {
      btn.addEventListener("click", () => {
        const inviteId = btn.dataset.id;
        const email = btn.dataset.email;
        window.FlowUI.confirmAction({
          title: "Revoke Invitation?",
          message: `Revoking the invitation for ${email} immediately invalidates its token.`,
          confirmLabel: "Revoke Invitation",
          confirmClass: "ff-btn-danger",
          onConfirm: async (modal) => {
            try {
              await window.FlowApi.revokeInvitation(inviteId);
              modal.hide();
              window.FlowUI.toast("Invitation revoked.", "success");
              await loadInvitations();
            } catch (err) {
              window.FlowUI.toast(err.message || "Could not revoke invitation.", "danger");
            }
          }
        });
      });
    });

    renderPagination(pagEl, pageData, (nextPage) => {
      state.page = nextPage;
      loadInvitations();
    });
  }

  async function loadInvitations() {
    showAlert("");
    renderLoading();
    try {
      const res = await window.FlowApi.listInvitations({
        search: state.search,
        status: state.status,
        page: state.page,
        size: state.size
      });
      renderInvitations(res.data);
    } catch (err) {
      showAlert(err.message || "Failed to load invitations.");
    }
  }

  async function initPage() {
    try {
      const meRes = await window.FlowApi.getCurrentUser();
      const me = meRes.data;
      window.FlowAuth.setUser(me);
      const isAdmin = Boolean(me?.roles?.includes("ADMIN"));

      if (!isAdmin) {
        document.getElementById("ff-invite-card")?.classList.add("d-none");
        const forbiddenEl = document.getElementById("ff-invite-forbidden");
        if (forbiddenEl) {
          forbiddenEl.classList.remove("d-none");
          forbiddenEl.innerHTML = renderEmptyState({
            title: "Administrator Access Required",
            description: "Only organization ADMIN users can create, view, or revoke organization invitations.",
            actionHtml: `<a href="dashboard.html" class="ff-btn ff-btn-primary ff-btn-sm">Back to Dashboard</a>`
          });
        }
        return;
      }

      document.getElementById("ff-new-invite-btn")?.classList.remove("d-none");

      const deptRes = await window.FlowApi.listDepartments({ status: "ACTIVE", page: 0, size: 100 });
      departments = deptRes.data?.items || [];
    } catch (err) {
      showAlert(err.message || "Failed to initialize invitations page.");
      return;
    }

    document.getElementById("ff-new-invite-btn")?.addEventListener("click", openInviteModal);
    document.getElementById("ff-close-preview-btn")?.addEventListener("click", () => {
      document.getElementById("ff-invite-dev-preview")?.classList.add("d-none");
    });
    document.getElementById("ff-copy-invite-link-btn")?.addEventListener("click", async () => {
      const input = document.getElementById("ff-preview-link-input");
      if (!input?.value) return;
      try {
        await navigator.clipboard.writeText(input.value);
        window.FlowUI.toast("Invitation link copied to clipboard.", "success");
      } catch {
        input.select();
        window.FlowUI.toast("Select and copy the link from the box.", "info");
      }
    });

    document.getElementById("ff-invite-search")?.addEventListener("input", (e) => {
      scheduleSearch(e.target.value);
    });
    document.getElementById("ff-invite-status")?.addEventListener("change", (e) => {
      state.status = e.target.value;
      state.page = 0;
      loadInvitations();
    });

    await loadInvitations();
  }

  initPage();
});
