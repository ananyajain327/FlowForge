/**
 * FlowForge Organization Management Page (Phase 4)
 */
document.addEventListener("DOMContentLoaded", () => {
  window.FlowShell.init({
    activeId: "organization",
    pageTitle: "Organization Settings"
  });

  const { escapeHtml, statusBadge, formatDate } = window.FlowUI;
  let currentOrg = null;
  let isAdmin = false;

  function showAlert(message, type = "danger") {
    const el = document.getElementById("ff-org-alert");
    if (!el) return;
    if (!message) {
      el.className = "alert d-none";
      el.textContent = "";
      return;
    }
    el.className = `alert alert-${type}`;
    el.textContent = message;
  }

  function populateForm(org) {
    document.getElementById("org-name").value = org.name || "";
    document.getElementById("org-slug").value = org.slug || "";
    document.getElementById("org-email").value = org.contactEmail || "";
    document.getElementById("org-phone").value = org.contactPhone || "";
    document.getElementById("org-industry").value = org.industry || "";
    document.getElementById("org-status").value = org.status || "ACTIVE";
    document.getElementById("org-description").value = org.description || "";

    document.getElementById("ff-org-status-badge").innerHTML = statusBadge(org.status);
    document.getElementById("ff-org-total-users").textContent = org.totalUsers ?? 0;
    document.getElementById("ff-org-total-depts").textContent = org.totalDepartments ?? 0;
    document.getElementById("ff-org-created-at").textContent = formatDate(org.createdAt);
    document.getElementById("ff-org-updated-at").textContent = `Updated: ${formatDate(org.updatedAt)}`;
    document.getElementById("ff-org-id-pill").textContent = `ID: ${org.id}`;
  }

  function applyRolePermissions(adminFlag) {
    isAdmin = adminFlag;
    const form = document.getElementById("ff-org-form");
    const actionsEl = document.getElementById("ff-org-actions");
    const createBtn = document.getElementById("ff-create-org-btn");
    const noteEl = document.getElementById("ff-org-access-note");

    form?.querySelectorAll("input, select, textarea").forEach((field) => {
      field.disabled = !isAdmin;
    });

    if (isAdmin) {
      actionsEl?.classList.remove("d-none");
      createBtn?.classList.remove("d-none");
      if (noteEl) {
        noteEl.textContent = "ADMIN access verified: changes apply immediately to your organization.";
      }
    } else {
      actionsEl?.classList.add("d-none");
      createBtn?.classList.add("d-none");
      if (noteEl) {
        noteEl.textContent = "Read-only view: only organization ADMIN users can modify organization settings.";
      }
    }
  }

  async function loadOrganization() {
    showAlert("");
    try {
      const [meRes, orgRes] = await Promise.all([
        window.FlowApi.getCurrentUser(),
        window.FlowApi.getMyOrganization()
      ]);
      window.FlowAuth.setUser(meRes.data);
      applyRolePermissions(Boolean(meRes.data?.roles?.includes("ADMIN")));
      currentOrg = orgRes.data;
      populateForm(currentOrg);
    } catch (err) {
      showAlert(err.message || "Failed to load organization details.");
    }
  }

  async function submitUpdate(payload) {
    const saveBtn = document.getElementById("ff-org-save-btn");
    window.FlowUI.setButtonLoading(saveBtn, true, "Saving...");
    try {
      const res = await window.FlowApi.updateOrganization(currentOrg.id, payload);
      currentOrg = res.data;
      populateForm(currentOrg);

      const cachedUser = window.FlowAuth.getUser();
      if (cachedUser) {
        cachedUser.organizationName = currentOrg.name;
        window.FlowAuth.setUser(cachedUser);
        document.querySelectorAll("[data-ff-user-org]").forEach((el) => {
          el.textContent = currentOrg.name;
        });
      }

      window.FlowUI.toast("Organization settings updated.", "success");
    } catch (err) {
      const fieldMsg = err.fieldErrors ? Object.values(err.fieldErrors).join(" ") : err.message;
      showAlert(fieldMsg || "Could not update organization settings.");
      window.FlowUI.toast(fieldMsg || "Update failed.", "danger");
    } finally {
      window.FlowUI.setButtonLoading(saveBtn, false);
    }
  }

  document.getElementById("ff-org-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    if (!isAdmin || !currentOrg) return;

    showAlert("");
    const form = e.currentTarget;
    form.classList.add("was-validated");
    if (!form.checkValidity()) {
      window.FlowUI.toast("Please fix the highlighted organization fields.", "warning");
      return;
    }

    const payload = {
      name: document.getElementById("org-name").value.trim(),
      slug: document.getElementById("org-slug").value.trim() || null,
      contactEmail: document.getElementById("org-email").value.trim() || null,
      contactPhone: document.getElementById("org-phone").value.trim() || null,
      industry: document.getElementById("org-industry").value.trim() || null,
      status: document.getElementById("org-status").value,
      description: document.getElementById("org-description").value.trim() || null
    };

    if (currentOrg.status !== "SUSPENDED" && payload.status === "SUSPENDED") {
      window.FlowUI.confirmAction({
        title: "Suspend Organization?",
        message:
          "Suspending the organization blocks member sign-in and API access until an administrator reactivates it. Continue?",
        confirmLabel: "Suspend Organization",
        confirmClass: "ff-btn-danger",
        onConfirm: async (modal) => {
          modal.hide();
          await submitUpdate(payload);
        }
      });
      return;
    }

    await submitUpdate(payload);
  });

  document.getElementById("ff-org-reset-btn")?.addEventListener("click", () => {
    if (currentOrg) {
      populateForm(currentOrg);
      document.getElementById("ff-org-form")?.classList.remove("was-validated");
      showAlert("");
    }
  });

  document.getElementById("ff-create-org-btn")?.addEventListener("click", () => {
    window.FlowUI.openModal({
      title: "Create New Organization",
      bodyHtml: `
        <form id="ff-new-org-form" novalidate>
          <div class="mb-3">
            <label for="new-org-name" class="ff-form-label">Organization Name</label>
            <input type="text" id="new-org-name" class="form-control ff-form-control" required minlength="2" maxlength="150">
          </div>
          <div class="mb-3">
            <label for="new-org-slug" class="ff-form-label">Slug (Optional)</label>
            <input type="text" id="new-org-slug" class="form-control ff-form-control" placeholder="auto-generated-if-blank" pattern="^[a-z0-9]+(?:-[a-z0-9]+)*$">
          </div>
          <div class="mb-3">
            <label for="new-org-email" class="ff-form-label">Organization Email (Optional)</label>
            <input type="email" id="new-org-email" class="form-control ff-form-control">
          </div>
          <div class="mb-0">
            <label for="new-org-industry" class="ff-form-label">Industry (Optional)</label>
            <input type="text" id="new-org-industry" class="form-control ff-form-control">
          </div>
        </form>
      `,
      confirmLabel: "Create Organization",
      onConfirm: async (modal) => {
        const form = document.getElementById("ff-new-org-form");
        form.classList.add("was-validated");
        if (!form.checkValidity()) return;

        try {
          const res = await window.FlowApi.createOrganization({
            name: document.getElementById("new-org-name").value.trim(),
            slug: document.getElementById("new-org-slug").value.trim() || null,
            contactEmail: document.getElementById("new-org-email").value.trim() || null,
            industry: document.getElementById("new-org-industry").value.trim() || null
          });
          modal.hide();
          window.FlowUI.toast(
            `Created organization "${escapeHtml(res.data.name)}" (${escapeHtml(res.data.slug)}).`,
            "success"
          );
        } catch (err) {
          window.FlowUI.toast(err.message || "Could not create organization.", "danger");
        }
      }
    });
  });

  loadOrganization();
});
