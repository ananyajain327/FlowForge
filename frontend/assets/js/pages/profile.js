/**
 * FlowForge User Profile Page (Phase 4)
 */
document.addEventListener("DOMContentLoaded", () => {
  window.FlowShell.init({
    activeId: "profile",
    pageTitle: "My Profile"
  });

  const { escapeHtml, statusBadge, formatDate } = window.FlowUI;

  function showAlert(message) {
    const el = document.getElementById("ff-profile-alert");
    if (!el) return;
    if (!message) {
      el.classList.add("d-none");
      el.textContent = "";
      return;
    }
    el.textContent = message;
    el.classList.remove("d-none");
  }

  function renderProfile(user) {
    document.getElementById("profile-fullname").value = user.fullName || "";
    document.getElementById("profile-email").value = user.email || "";
    document.getElementById("ff-profile-org").textContent = user.organizationName || "—";
    document.getElementById("ff-profile-dept").textContent = user.departmentName || "Unassigned";
    document.getElementById("ff-profile-created").textContent = formatDate(user.createdAt);
    document.getElementById("ff-profile-status-badge").innerHTML = statusBadge(
      user.active ? "ACTIVE" : "INACTIVE"
    );
    document.getElementById("ff-profile-roles").innerHTML = (user.roles || [])
      .map((r) => `<span class="ff-badge ff-badge-teal me-1">${escapeHtml(r)}</span>`)
      .join("");
  }

  async function loadProfile() {
    showAlert("");
    try {
      const res = await window.FlowApi.getCurrentUser();
      window.FlowAuth.setUser(res.data);
      renderProfile(res.data);
    } catch (err) {
      showAlert(err.message || "Could not load your profile.");
    }
  }

  document.getElementById("ff-profile-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    showAlert("");
    const form = e.currentTarget;
    form.classList.add("was-validated");
    if (!form.checkValidity()) return;

    const fullName = document.getElementById("profile-fullname").value.trim();
    const saveBtn = document.getElementById("ff-profile-save-btn");
    window.FlowUI.setButtonLoading(saveBtn, true, "Saving...");

    try {
      const res = await window.FlowApi.updateCurrentUser({ fullName });
      window.FlowAuth.setUser(res.data);
      renderProfile(res.data);
      document.querySelectorAll("[data-ff-user-name]").forEach((el) => {
        el.textContent = res.data.fullName;
      });
      window.FlowUI.toast("Profile updated successfully.", "success");
    } catch (err) {
      showAlert(err.message || "Could not update profile.");
      window.FlowUI.toast(err.message || "Update failed.", "danger");
    } finally {
      window.FlowUI.setButtonLoading(saveBtn, false);
    }
  });

  loadProfile();
});
