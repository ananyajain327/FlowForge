/**
 * FlowForge Application Shell (Phase 3)
 * Renders the shared dark navy sidebar, responsive top navbar, notification bell, and authenticated user menu.
 */
window.FlowShell = (() => {
  const NAV_GROUPS = [
    {
      label: "Workspace",
      items: [
        { id: "dashboard", label: "Dashboard", href: "dashboard.html", icon: "grid" },
        { id: "profile", label: "My Profile", href: "profile.html", icon: "user" },
        { id: "components", label: "UI Design System", href: "components.html", icon: "layers", pill: "UI Kit" }
      ]
    },
    {
      label: "Organization & People",
      items: [
        { id: "organization", label: "Organization", href: "organization.html", icon: "building" },
        { id: "departments", label: "Departments", href: "departments.html", icon: "briefcase" },
        { id: "users", label: "Users", href: "users.html", icon: "users", roles: ["ADMIN", "MANAGER"] },
        { id: "invitations", label: "Invitations", href: "invitations.html", icon: "mail", roles: ["ADMIN"] }
      ]
    },
    {
      label: "Automation",
      items: [
        { id: "workflows", label: "Workflows", href: "workflows.html", icon: "git-branch" },
        { id: "workflow-templates", label: "Templates", href: "workflow-templates.html", icon: "copy" },
        { id: "requests", label: "My Requests", href: "module-preview.html?module=requests", icon: "file-text" },
        { id: "tasks", label: "Task Inbox", href: "module-preview.html?module=tasks", icon: "check-square" },
        { id: "sla", label: "SLA Monitor", href: "module-preview.html?module=sla", icon: "clock" }
      ]
    },
    {
      label: "Insights & Admin",
      items: [
        { id: "analytics", label: "Analytics", href: "module-preview.html?module=analytics", icon: "bar-chart" },
        { id: "audit", label: "Audit Logs", href: "module-preview.html?module=audit", icon: "shield" },
        { id: "ai", label: "AI Copilot", href: "module-preview.html?module=ai", icon: "sparkles" }
      ]
    }
  ];

  const SAMPLE_NOTIFICATIONS = [
    {
      id: "n1",
      title: "Sample: Purchase Request Assigned",
      detail: "REQ-2026-0142 awaits Dept Head review (mock preview).",
      time: "10m ago",
      unread: true
    },
    {
      id: "n2",
      title: "Sample: SLA Reminder",
      detail: "IT Equipment Request is within 2h of target SLA.",
      time: "1h ago",
      unread: true
    }
  ];

  function getIconSvg(name) {
    const icons = {
      grid: '<rect x="3" y="3" width="7" height="7" rx="1.5"></rect><rect x="14" y="3" width="7" height="7" rx="1.5"></rect><rect x="3" y="14" width="7" height="7" rx="1.5"></rect><rect x="14" y="14" width="7" height="7" rx="1.5"></rect>',
      layers: '<polygon points="12 2 2 7 12 12 22 7 12 2"></polygon><polyline points="2 12 12 17 22 12"></polyline><polyline points="2 17 12 22 22 17"></polyline>',
      "git-branch": '<line x1="6" y1="3" x2="6" y2="15"></line><circle cx="18" cy="6" r="3"></circle><circle cx="6" cy="18" r="3"></circle><path d="M18 9a9 9 0 0 1-9 9"></path>',
      "file-text": '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"></path><polyline points="14 2 14 8 20 8"></polyline><line x1="16" y1="13" x2="8" y2="13"></line><line x1="16" y1="17" x2="8" y2="17"></line>',
      "check-square": '<polyline points="9 11 12 14 22 4"></polyline><path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11"></path>',
      clock: '<circle cx="12" cy="12" r="10"></circle><polyline points="12 6 12 12 16 14"></polyline>',
      "bar-chart": '<line x1="12" y1="20" x2="12" y2="10"></line><line x1="18" y1="20" x2="18" y2="4"></line><line x1="6" y1="20" x2="6" y2="16"></line>',
      shield: '<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"></path>',
      sparkles: '<path d="M12 3l1.8 4.2L18 9l-4.2 1.8L12 15l-1.8-4.2L6 9l4.2-1.8L12 3z"></path><path d="M19 15l.9 2.1L22 18l-2.1.9L19 21l-.9-2.1L16 18l2.1-.9L19 15z"></path>',
      users: '<path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"></path><circle cx="9" cy="7" r="4"></circle><path d="M23 21v-2a4 4 0 0 0-3-3.87"></path><path d="M16 3.13a4 4 0 0 1 0 7.75"></path>',
      user: '<path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"></path><circle cx="12" cy="7" r="4"></circle>',
      building: '<rect x="4" y="2" width="16" height="20" rx="2" ry="2"></rect><path d="M9 22v-4h6v4"></path><path d="M8 6h.01"></path><path d="M16 6h.01"></path><path d="M12 6h.01"></path><path d="M12 10h.01"></path><path d="M12 14h.01"></path><path d="M16 10h.01"></path><path d="M16 14h.01"></path><path d="M8 10h.01"></path><path d="M8 14h.01"></path>',
      briefcase: '<rect x="2" y="7" width="20" height="14" rx="2" ry="2"></rect><path d="M16 21V5a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v16"></path>',
      mail: '<path d="M4 4h16c1.1 0 2 .9 2 2v12c0 1.1-.9 2-2 2H4c-1.1 0-2-.9-2-2V6c0-1.1.9-2 2-2z"></path><polyline points="22,6 12,13 2,6"></polyline>',
      copy: '<rect x="9" y="9" width="13" height="13" rx="2" ry="2"></rect><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"></path>'
    };
    const path = icons[name] || icons.grid;
    return `<svg class="ff-nav-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${path}</svg>`;
  }

  function getInitials(fullName) {
    if (!fullName) return "FF";
    const parts = fullName.trim().split(/\s+/);
    if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
    return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
  }

  function applyUserToTopbar(user) {
    const displayName = user?.fullName || "Guest Visitor";
    const displayEmail = user?.email || "Not signed in";
    const displayOrg = user?.organizationName || "UI Preview";
    const primaryRole = user?.roles?.length ? user.roles.join(", ") : "GUEST";
    const initials = getInitials(displayName);

    document.querySelectorAll("[data-ff-user-name]").forEach((el) => {
      el.textContent = displayName;
    });
    document.querySelectorAll("[data-ff-user-email]").forEach((el) => {
      el.textContent = displayEmail;
    });
    document.querySelectorAll("[data-ff-user-org]").forEach((el) => {
      el.textContent = displayOrg;
    });
    document.querySelectorAll("[data-ff-role-label]").forEach((el) => {
      el.textContent = primaryRole;
    });
    document.querySelectorAll("[data-ff-user-initials]").forEach((el) => {
      el.textContent = initials;
    });
  }

  function init({ activeId, pageTitle, onSearch = null, requireAuth = true }) {
    if (requireAuth && window.FlowAuth && !window.FlowAuth.requireAuth("login.html")) {
      return;
    }

    const user = window.FlowAuth?.getUser() || null;
    const sidebarHost = document.getElementById("ff-shell-sidebar");
    const topbarHost = document.getElementById("ff-shell-topbar");
    const { escapeHtml } = window.FlowUI;

    if (sidebarHost) {
      const userRoles = user?.roles || [];
      const navHtml = NAV_GROUPS.map((group) => {
        const visibleItems = group.items.filter(
          (item) => !item.roles || item.roles.some((r) => userRoles.includes(r))
        );
        if (visibleItems.length === 0) return "";
        const links = visibleItems
          .map((item) => {
            const activeClass = item.id === activeId ? "active" : "";
            const pillHtml = item.pill
              ? `<span class="ff-nav-pill ${item.id === "components" ? "ff-nav-pill--accent" : ""}">${escapeHtml(item.pill)}</span>`
              : "";
            return `
              <a class="ff-nav-link ${activeClass}" href="${escapeHtml(item.href)}" title="${escapeHtml(item.label)}">
                ${getIconSvg(item.icon)}
                <span class="ff-nav-label">${escapeHtml(item.label)}</span>
                ${pillHtml}
              </a>
            `;
          })
          .join("");
        return `<div class="ff-nav-section-label">${escapeHtml(group.label)}</div>${links}`;
      }).join("");

      sidebarHost.innerHTML = `
        <aside class="ff-sidebar" aria-label="Primary Sidebar">
          <div class="ff-sidebar-brand">
            <a class="ff-brand-link" href="../index.html">
              <svg width="28" height="28" viewBox="0 0 32 32" fill="none" aria-hidden="true">
                <rect width="32" height="32" rx="8" fill="#0D9488"/>
                <path d="M9 11h10l4 5-4 5H9l4-5-4-5z" fill="#FFFFFF"/>
              </svg>
              <span class="ff-brand-text">FlowForge</span>
            </a>
            <button type="button" class="btn btn-sm text-white-50 d-lg-none" id="ff-mobile-close-btn" aria-label="Close sidebar">✕</button>
          </div>
          <nav class="ff-sidebar-nav">${navHtml}</nav>
          <div class="ff-sidebar-footer">
            <div class="ff-sidebar-footer-text">
              <div class="fw-semibold text-white" data-ff-user-org></div>
              <div>Phase 5 • Workflow Builder</div>
            </div>
          </div>
        </aside>
        <div class="ff-sidebar-backdrop" id="ff-sidebar-backdrop"></div>
      `;
    }

    if (topbarHost) {
      topbarHost.innerHTML = `
        <header class="ff-topbar">
          <div class="ff-topbar-left">
            <button type="button" class="ff-icon-btn" id="ff-sidebar-toggle" aria-label="Toggle navigation sidebar" title="Toggle sidebar">
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <line x1="3" y1="6" x2="21" y2="6"></line>
                <line x1="3" y1="12" x2="21" y2="12"></line>
                <line x1="3" y1="18" x2="21" y2="18"></line>
              </svg>
            </button>
            <h1 class="ff-topbar-title">${escapeHtml(pageTitle)}</h1>
          </div>

          <div class="ff-topbar-right">
            <div class="ff-topbar-search">
              <svg class="ff-topbar-search-icon" width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <circle cx="11" cy="11" r="8"></circle>
                <line x1="21" y1="21" x2="16.65" y2="16.65"></line>
              </svg>
              <input type="search" class="form-control" id="ff-topbar-search-input" placeholder="Search requests, tasks..." aria-label="Search">
            </div>

            <span class="ff-badge ff-badge-teal ff-role-badge-topbar" data-ff-role-label></span>

            <div class="dropdown">
              <button class="ff-icon-btn" type="button" id="ff-notif-btn" data-bs-toggle="dropdown" aria-expanded="false" aria-label="Notifications">
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                  <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"></path>
                  <path d="M13.73 21a2 2 0 0 1-3.46 0"></path>
                </svg>
                <span class="ff-notif-dot" id="ff-notif-dot"></span>
              </button>
              <div class="dropdown-menu dropdown-menu-end ff-dropdown-menu ff-notif-menu" aria-labelledby="ff-notif-btn">
                <div class="d-flex align-items-center justify-content-between px-2 py-1 border-bottom mb-1">
                  <span class="fw-bold small">Notifications (Preview)</span>
                  <button type="button" class="btn btn-link btn-sm p-0 text-decoration-none" id="ff-mark-all-read">Mark all read</button>
                </div>
                <div id="ff-notif-list"></div>
                <div class="pt-1 text-center border-top mt-1">
                  <a class="small fw-semibold" href="module-preview.html?module=notifications">Open Notification Center →</a>
                </div>
              </div>
            </div>

            <div class="dropdown">
              <button class="btn btn-light border d-flex align-items-center gap-2 py-1 px-2" type="button" id="ff-profile-btn" data-bs-toggle="dropdown" aria-expanded="false">
                <span class="ff-avatar" data-ff-user-initials></span>
                <span class="d-none d-md-inline text-start lh-sm">
                  <span class="d-block fw-semibold small text-dark" data-ff-user-name></span>
                  <span class="d-block text-muted" style="font-size: 0.7rem;" data-ff-role-label></span>
                </span>
              </button>
              <ul class="dropdown-menu dropdown-menu-end ff-dropdown-menu" aria-labelledby="ff-profile-btn">
                <li class="px-2 py-1 border-bottom mb-1">
                  <div class="fw-bold small" data-ff-user-name></div>
                  <div class="text-muted" style="font-size: 0.75rem;" data-ff-user-email></div>
                  <div class="text-secondary mt-1" style="font-size: 0.72rem;">Org: <span data-ff-user-org></span></div>
                </li>
                ${
                  user
                    ? `<li><a class="dropdown-item small" href="profile.html">My Profile</a></li>
                       <li><button type="button" class="dropdown-item small" id="ff-edit-profile-btn">Quick Edit Name</button></li>
                       <li><a class="dropdown-item small" href="organization.html">Organization Details</a></li>
                       <li><hr class="dropdown-divider"></li>
                       <li><button type="button" class="dropdown-item small text-danger" id="ff-logout-btn">Sign Out</button></li>`
                    : `<li><a class="dropdown-item small fw-semibold" href="login.html">Sign In</a></li>
                       <li><a class="dropdown-item small" href="register.html">Create Account</a></li>`
                }
              </ul>
            </div>
          </div>
        </header>
      `;
    }

    applyUserToTopbar(user);
    bindShellEvents(onSearch);
    renderNotifications();
    refreshAuthenticatedProfile();
  }

  async function refreshAuthenticatedProfile() {
    if (!window.FlowAuth?.isAuthenticated() || !window.FlowApi?.getCurrentUser) {
      return;
    }
    try {
      const res = await window.FlowApi.getCurrentUser();
      if (res?.data) {
        window.FlowAuth.setUser(res.data);
        applyUserToTopbar(res.data);
      }
    } catch {
      // 401 is handled centrally in FlowApi; ignore transient offline errors here
    }
  }

  function openProfileEditModal() {
    const currentUser = window.FlowAuth?.getUser();
    const { escapeHtml } = window.FlowUI;
    window.FlowUI.openModal({
      title: "Update Profile",
      bodyHtml: `
        <form id="ff-edit-profile-form">
          <div class="mb-3">
            <label for="ff-profile-fullname" class="ff-form-label">Full Name</label>
            <input type="text" id="ff-profile-fullname" class="form-control ff-form-control" value="${escapeHtml(currentUser?.fullName || "")}" minlength="2" maxlength="150" required>
          </div>
          <p class="small text-muted mb-0">Email, organization, and assigned roles are managed securely on the server.</p>
        </form>
      `,
      confirmLabel: "Save Name",
      onConfirm: async (modal) => {
        const input = document.getElementById("ff-profile-fullname");
        const fullName = input?.value.trim() || "";
        if (fullName.length < 2) {
          window.FlowUI.toast("Full name must be at least 2 characters.", "warning");
          return;
        }
        try {
          const res = await window.FlowApi.updateCurrentUser({ fullName });
          window.FlowAuth.setUser(res.data);
          applyUserToTopbar(res.data);
          modal.hide();
          window.FlowUI.toast("Profile updated.", "success");
        } catch (err) {
          window.FlowUI.toast(err.message || "Could not update profile.", "danger");
        }
      }
    });
  }

  function bindShellEvents(onSearch) {
    const toggleBtn = document.getElementById("ff-sidebar-toggle");
    const closeBtn = document.getElementById("ff-mobile-close-btn");
    const backdrop = document.getElementById("ff-sidebar-backdrop");

    const toggleSidebar = () => {
      if (window.innerWidth < 992) {
        document.body.classList.toggle("ff-mobile-sidebar-open");
      } else {
        document.body.classList.toggle("ff-sidebar-collapsed");
      }
    };

    toggleBtn?.addEventListener("click", toggleSidebar);
    closeBtn?.addEventListener("click", () => document.body.classList.remove("ff-mobile-sidebar-open"));
    backdrop?.addEventListener("click", () => document.body.classList.remove("ff-mobile-sidebar-open"));

    document.getElementById("ff-edit-profile-btn")?.addEventListener("click", openProfileEditModal);
    document.getElementById("ff-logout-btn")?.addEventListener("click", () => {
      window.FlowAuth.logout("login.html");
    });

    document.getElementById("ff-mark-all-read")?.addEventListener("click", (e) => {
      e.stopPropagation();
      SAMPLE_NOTIFICATIONS.forEach((n) => {
        n.unread = false;
      });
      renderNotifications();
      window.FlowUI.toast("All sample notifications marked as read.", "success");
    });

    const searchInput = document.getElementById("ff-topbar-search-input");
    if (searchInput) {
      searchInput.addEventListener("input", () => {
        if (typeof onSearch === "function") {
          onSearch(searchInput.value);
        }
      });
      searchInput.addEventListener("keydown", (e) => {
        if (e.key === "Enter" && typeof onSearch !== "function") {
          window.FlowUI.toast("Global search connects to the backend API in Phase 7.", "info");
        }
      });
    }
  }

  function renderNotifications() {
    const listEl = document.getElementById("ff-notif-list");
    const dotEl = document.getElementById("ff-notif-dot");
    if (!listEl) return;

    const { escapeHtml } = window.FlowUI;
    const unreadCount = SAMPLE_NOTIFICATIONS.filter((n) => n.unread).length;
    if (dotEl) {
      dotEl.style.display = unreadCount > 0 ? "block" : "none";
    }

    listEl.innerHTML = SAMPLE_NOTIFICATIONS.map(
      (n) => `
      <div class="ff-notif-item ${n.unread ? "unread" : ""}" data-notif-id="${escapeHtml(n.id)}">
        <div class="d-flex justify-content-between gap-2">
          <span class="fw-semibold small">${escapeHtml(n.title)}</span>
          <span class="text-muted" style="font-size: 0.7rem;">${escapeHtml(n.time)}</span>
        </div>
        <div class="text-secondary" style="font-size: 0.78rem;">${escapeHtml(n.detail)}</div>
      </div>
    `
    ).join("");

    listEl.querySelectorAll(".ff-notif-item").forEach((item) => {
      item.addEventListener("click", () => {
        const target = SAMPLE_NOTIFICATIONS.find((n) => n.id === item.dataset.notifId);
        if (target && target.unread) {
          target.unread = false;
          renderNotifications();
        }
        window.FlowUI.toast("Notification preview clicked. Live inbox arrives in Phase 10.", "info");
      });
    });
  }

  return { init };
})();
