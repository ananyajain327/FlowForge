/**
 * FlowForge Invitation Acceptance Page (Phase 4)
 */
document.addEventListener("DOMContentLoaded", () => {
  const { escapeHtml, statusBadge, formatDate } = window.FlowUI;
  let verifiedToken = "";

  function showError(message) {
    const el = document.getElementById("ff-invite-validate-error");
    if (!el) return;
    if (!message) {
      el.classList.add("d-none");
      el.textContent = "";
      return;
    }
    el.textContent = message;
    el.classList.remove("d-none");
  }

  document.querySelectorAll("[data-toggle-password]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const targetId = btn.getAttribute("data-toggle-password");
      const input = document.getElementById(targetId);
      if (!input) return;
      const isHidden = input.type === "password";
      input.type = isHidden ? "text" : "password";
      btn.textContent = isHidden ? "Hide" : "Show";
    });
  });

  const passwordInput = document.getElementById("accept-password");
  const meterBar = document.getElementById("ff-accept-meter-bar");
  const meterLabel = document.getElementById("ff-accept-meter-label");
  passwordInput?.addEventListener("input", () => {
    const val = passwordInput.value;
    let score = 0;
    if (val.length >= 8) score++;
    if (/[a-z]/.test(val) && /[A-Z]/.test(val)) score++;
    if (/[0-9]/.test(val)) score++;
    if (/[^A-Za-z0-9]/.test(val)) score++;

    const widths = ["0%", "25%", "50%", "75%", "100%"];
    const colors = ["#e2e8f0", "#dc2626", "#d97706", "#0284c7", "#059669"];
    const labels = [
      "Use 8+ chars with uppercase, lowercase, and a number",
      "Weak — add uppercase, lowercase, and a number",
      "Fair — add a number or special character",
      "Good — meets FlowForge password rules",
      "Strong password"
    ];
    if (meterBar) {
      meterBar.style.width = widths[score];
      meterBar.style.backgroundColor = colors[score];
    }
    if (meterLabel) {
      meterLabel.textContent = labels[score];
    }
  });

  async function verifyToken(token) {
    showError("");
    const summaryEl = document.getElementById("ff-invite-summary");
    const formEl = document.getElementById("ff-accept-invite-form");
    summaryEl?.classList.add("d-none");
    formEl?.classList.add("d-none");
    verifiedToken = "";

    const trimmed = (token || "").trim();
    if (!trimmed) {
      showError("Please enter an invitation token.");
      return;
    }

    try {
      const res = await window.FlowApi.validateInvitation(trimmed);
      const info = res.data;
      if (summaryEl) {
        summaryEl.classList.remove("d-none");
        summaryEl.innerHTML = `
          <div class="d-flex justify-content-between align-items-center mb-2">
            <span class="fw-bold small">${escapeHtml(info.organizationName)}</span>
            ${statusBadge(info.status)}
          </div>
          <dl class="row small mb-0">
            <dt class="col-4 text-muted">Email</dt><dd class="col-8">${escapeHtml(info.email)}</dd>
            <dt class="col-4 text-muted">Role</dt><dd class="col-8"><span class="ff-badge ff-badge-teal">${escapeHtml(info.role)}</span></dd>
            <dt class="col-4 text-muted">Department</dt><dd class="col-8">${escapeHtml(info.departmentName || "Unassigned")}</dd>
            <dt class="col-4 text-muted">Expires</dt><dd class="col-8">${escapeHtml(formatDate(info.expiresAt))}</dd>
          </dl>
        `;
      }

      if (!info.valid) {
        showError(info.message || "This invitation is no longer valid.");
        return;
      }

      verifiedToken = trimmed;
      formEl?.classList.remove("d-none");
    } catch (err) {
      showError(err.message || "Invitation token could not be verified.");
    }
  }

  document.getElementById("ff-verify-token-btn")?.addEventListener("click", () => {
    const val = document.getElementById("invite-token-input")?.value || "";
    verifyToken(val);
  });

  document.getElementById("ff-accept-invite-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    showError("");

    const passInput = document.getElementById("accept-password");
    const confirmInput = document.getElementById("accept-confirm");
    const strongPattern = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).{8,100}$/;

    if (passInput && !strongPattern.test(passInput.value)) {
      passInput.setCustomValidity("Include 8+ characters, uppercase, lowercase, and a number.");
    } else if (passInput) {
      passInput.setCustomValidity("");
    }

    if (passInput && confirmInput && passInput.value !== confirmInput.value) {
      confirmInput.setCustomValidity("Passwords do not match");
    } else if (confirmInput) {
      confirmInput.setCustomValidity("");
    }

    const form = e.currentTarget;
    form.classList.add("was-validated");
    if (!form.checkValidity()) {
      window.FlowUI.toast("Please fix the highlighted fields.", "warning");
      return;
    }

    const submitBtn = document.getElementById("ff-accept-submit-btn");
    window.FlowUI.setButtonLoading(submitBtn, true, "Joining organization...");
    try {
      const res = await window.FlowApi.acceptInvitation({
        token: verifiedToken,
        fullName: document.getElementById("accept-fullname").value.trim(),
        password: passInput.value,
        confirmPassword: confirmInput.value
      });
      window.FlowAuth.saveSession(res.data, false);
      window.FlowUI.toast("Welcome to FlowForge! Account created.", "success");
      window.location.href = "dashboard.html";
    } catch (err) {
      const msg = err.fieldErrors ? Object.values(err.fieldErrors).join(" ") : err.message;
      showError(msg || "Could not accept invitation.");
      window.FlowUI.toast(msg || "Could not accept invitation.", "danger");
    } finally {
      window.FlowUI.setButtonLoading(submitBtn, false);
    }
  });

  const params = new URLSearchParams(window.location.search);
  const urlToken = params.get("token");
  if (urlToken) {
    const input = document.getElementById("invite-token-input");
    if (input) input.value = urlToken;
    verifyToken(urlToken);
  }
});
