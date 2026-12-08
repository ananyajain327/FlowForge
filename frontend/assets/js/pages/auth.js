/**
 * FlowForge Authentication Pages Controller (Phase 3)
 * Connects login.html and register.html to real /api/v1/auth endpoints.
 */
document.addEventListener("DOMContentLoaded", () => {
  const params = new URLSearchParams(window.location.search);
  if (params.get("loggedOut") === "1") {
    window.FlowUI.toast("You have been signed out.", "info");
  } else if (params.get("expired") === "1") {
    window.FlowUI.toast("Your session expired or was revoked. Please sign in again.", "warning");
  } else if (window.FlowAuth) {
    window.FlowAuth.redirectIfAuthenticated("dashboard.html");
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

  const regPassword = document.getElementById("reg-password");
  const meterBar = document.getElementById("ff-password-meter-bar");
  const meterLabel = document.getElementById("ff-password-meter-label");

  if (regPassword && meterBar && meterLabel) {
    regPassword.addEventListener("input", () => {
      const val = regPassword.value;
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

      meterBar.style.width = widths[score];
      meterBar.style.backgroundColor = colors[score];
      meterLabel.textContent = labels[score];
    });
  }

  function showInlineAlert(elementId, message) {
    const el = document.getElementById(elementId);
    if (!el) return;
    if (!message) {
      el.classList.add("d-none");
      el.textContent = "";
      return;
    }
    el.textContent = message;
    el.classList.remove("d-none");
  }

  const loginForm = document.getElementById("ff-login-form");
  if (loginForm) {
    loginForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      showInlineAlert("ff-auth-error", "");
      loginForm.classList.add("was-validated");

      if (!loginForm.checkValidity()) {
        window.FlowUI.toast("Please enter your email and password.", "warning");
        return;
      }

      const email = document.getElementById("login-email").value.trim();
      const password = document.getElementById("login-password").value;
      const remember = Boolean(document.getElementById("login-remember")?.checked);
      const submitBtn = document.getElementById("ff-login-submit");

      window.FlowUI.setButtonLoading(submitBtn, true, "Signing in...");
      try {
        const res = await window.FlowApi.login({ email, password });
        window.FlowAuth.saveSession(res.data, remember);
        window.FlowUI.toast("Signed in successfully.", "success");
        window.location.href = "dashboard.html";
      } catch (err) {
        showInlineAlert("ff-auth-error", err.message || "Unable to sign in.");
        window.FlowUI.toast(err.message || "Login failed.", "danger");
      } finally {
        window.FlowUI.setButtonLoading(submitBtn, false);
      }
    });
  }


  const registerForm = document.getElementById("ff-register-form");
  if (registerForm) {
    const modeSelect = document.getElementById("reg-account-mode");
    const secretWrap = document.getElementById("reg-bootstrap-secret-wrap");
    const modeHint = document.getElementById("reg-mode-hint");
    modeSelect?.addEventListener("change", () => {
      const isBootstrap = modeSelect.value === "bootstrap-admin";
      secretWrap?.classList.toggle("d-none", !isBootstrap);
      if (modeHint) {
        modeHint.innerHTML = isBootstrap
          ? "Initializes the very first <strong>ADMIN</strong> account on a fresh server (only works when zero admins exist)."
          : "Public sign-up creates a <strong>Requester</strong> account. Approvers, Managers, and additional Admins are assigned by an Admin via <strong>Invitations</strong> or <strong>Users</strong>.";
      }
    });

    registerForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      showInlineAlert("ff-auth-error", "");

      const passInput = document.getElementById("reg-password");
      const confirmInput = document.getElementById("reg-confirm-password");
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

      registerForm.classList.add("was-validated");
      if (!registerForm.checkValidity()) {
        window.FlowUI.toast("Please fix the highlighted registration fields.", "warning");
        return;
      }

      const payload = {
        organizationName: document.getElementById("reg-org").value.trim(),
        fullName: document.getElementById("reg-name").value.trim(),
        email: document.getElementById("reg-email").value.trim(),
        password: passInput.value,
        confirmPassword: confirmInput.value
      };

      const isBootstrap = document.getElementById("reg-account-mode")?.value === "bootstrap-admin";
      const bootstrapSecret = document.getElementById("reg-bootstrap-secret")?.value || "";
      const submitBtn = document.getElementById("ff-register-submit");
      window.FlowUI.setButtonLoading(submitBtn, true, isBootstrap ? "Bootstrapping admin..." : "Creating account...");

      try {
        const res = isBootstrap
          ? await window.FlowApi.bootstrapAdmin(payload, bootstrapSecret)
          : await window.FlowApi.register(payload);
        window.FlowAuth.saveSession(res.data, false);
        window.FlowUI.toast(
          isBootstrap
            ? "Workspace bootstrapped! Signed in as initial ADMIN."
            : "Workspace created! Signed in with REQUESTER role.",
          "success"
        );
        window.location.href = "dashboard.html";
      } catch (err) {
        const fieldMsg = err.fieldErrors
          ? Object.values(err.fieldErrors).join(" ")
          : err.message;
        showInlineAlert("ff-auth-error", fieldMsg || "Registration failed.");
        window.FlowUI.toast(fieldMsg || "Registration failed.", "danger");
      } finally {
        window.FlowUI.setButtonLoading(submitBtn, false);
      }
    });
  }
});
