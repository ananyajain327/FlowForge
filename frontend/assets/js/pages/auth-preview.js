/**
 * FlowForge Auth Pages UI Preview (Phase 1)
 * Client-side validation, password visibility toggle, and strength meter.
 * Backend JWT authentication connects in Phase 3.
 */
document.addEventListener("DOMContentLoaded", () => {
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

  const regPassword = document.getElementById("reg-password");
  const meterBar = document.getElementById("ff-password-meter-bar");
  const meterLabel = document.getElementById("ff-password-meter-label");

  if (regPassword && meterBar && meterLabel) {
    regPassword.addEventListener("input", () => {
      const val = regPassword.value;
      let score = 0;
      if (val.length >= 8) score++;
      if (/[A-Z]/.test(val)) score++;
      if (/[0-9]/.test(val)) score++;
      if (/[^A-Za-z0-9]/.test(val)) score++;

      const widths = ["0%", "25%", "50%", "75%", "100%"];
      const colors = ["#e2e8f0", "#dc2626", "#d97706", "#0284c7", "#059669"];
      const labels = ["Enter at least 8 characters", "Weak", "Fair", "Good", "Strong"];

      meterBar.style.width = widths[score];
      meterBar.style.backgroundColor = colors[score];
      meterLabel.textContent = labels[score];
    });
  }

  const loginForm = document.getElementById("ff-login-form");
  if (loginForm) {
    loginForm.addEventListener("submit", (e) => {
      e.preventDefault();
      loginForm.classList.add("was-validated");
      if (!loginForm.checkValidity()) {
        window.FlowUI.toast("Please enter a valid email and password.", "warning");
        return;
      }

      const submitBtn = document.getElementById("ff-login-submit");
      window.FlowUI.setButtonLoading(submitBtn, true, "Checking...");
      setTimeout(() => {
        window.FlowUI.setButtonLoading(submitBtn, false);
        window.FlowUI.openModal({
          title: "Phase 1 UI Preview",
          bodyHtml: `
            <p class="mb-2">Login form validation passed.</p>
            <p class="text-secondary small mb-0">Real JWT authentication and Spring Security connect in <strong>Phase 3</strong>. You can explore the interactive dashboard shell now.</p>
          `,
          confirmLabel: "Open Dashboard Preview",
          onConfirm: () => {
            window.location.href = "dashboard.html";
          }
        });
      }, 450);
    });
  }

  const forgotLink = document.getElementById("ff-forgot-password-link");
  if (forgotLink) {
    forgotLink.addEventListener("click", (e) => {
      e.preventDefault();
      window.FlowUI.openModal({
        title: "Reset Password (Planned — Phase 3)",
        bodyHtml: `
          <p class="text-secondary small mb-3">Password reset emails will be wired in Phase 3 &amp; Phase 10 via Spring Mail.</p>
          <label for="ff-reset-email" class="ff-form-label">Work Email</label>
          <input type="email" id="ff-reset-email" class="form-control ff-form-control" placeholder="you@organization.edu">
        `,
        confirmLabel: "Preview Notice",
        onConfirm: (modal) => {
          modal.hide();
          window.FlowUI.toast("Password reset endpoint will be implemented in Phase 3.", "info");
        }
      });
    });
  }

  const registerForm = document.getElementById("ff-register-form");
  if (registerForm) {
    registerForm.addEventListener("submit", (e) => {
      e.preventDefault();
      const pass = document.getElementById("reg-password");
      const confirm = document.getElementById("reg-confirm-password");

      if (pass && confirm && pass.value !== confirm.value) {
        confirm.setCustomValidity("Passwords do not match");
      } else if (confirm) {
        confirm.setCustomValidity("");
      }

      registerForm.classList.add("was-validated");
      if (!registerForm.checkValidity()) {
        window.FlowUI.toast("Please fix the highlighted registration fields.", "warning");
        return;
      }

      const submitBtn = document.getElementById("ff-register-submit");
      window.FlowUI.setButtonLoading(submitBtn, true, "Validating...");
      setTimeout(() => {
        window.FlowUI.setButtonLoading(submitBtn, false);
        window.FlowUI.openModal({
          title: "Registration UI Validated",
          bodyHtml: `
            <p class="mb-2">Organization and admin account fields are valid.</p>
            <p class="text-secondary small mb-0">Actual organization provisioning and BCrypt password hashing will be implemented in <strong>Phase 3–4</strong>.</p>
          `,
          confirmLabel: "Open Dashboard Preview",
          onConfirm: () => {
            window.location.href = "dashboard.html";
          }
        });
      }, 450);
    });
  }
});
