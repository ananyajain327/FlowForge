(() => {
  let currentPage = 0;
  const pageSize = 15;
  let totalPages = 0;

  document.addEventListener("DOMContentLoaded", () => {
    window.FlowShell.init({
      activeId: "notifications",
      pageTitle: "Notification Center",
      onSearch: (val) => {
        const input = document.getElementById("ff-notif-filter-search");
        if (input) input.value = val;
        currentPage = 0;
        loadNotifications();
      }
    });

    ["ff-notif-filter-read", "ff-notif-filter-type", "ff-notif-filter-from", "ff-notif-filter-to"].forEach((id) => {
      document.getElementById(id)?.addEventListener("change", () => {
        currentPage = 0;
        loadNotifications();
      });
    });

    document.getElementById("ff-notif-filter-search")?.addEventListener("input", () => {
      currentPage = 0;
      loadNotifications();
    });

    document.getElementById("ff-notif-prev")?.addEventListener("click", () => {
      if (currentPage > 0) {
        currentPage--;
        loadNotifications();
      }
    });

    document.getElementById("ff-notif-next")?.addEventListener("click", () => {
      if (currentPage + 1 < totalPages) {
        currentPage++;
        loadNotifications();
      }
    });

    document.getElementById("ff-notif-page-mark-all")?.addEventListener("click", async () => {
      try {
        await window.FlowApi.markAllNotificationsRead();
        window.FlowUI.toast("All notifications marked as read.", "success");
        await loadNotifications();
        window.FlowShell.refreshNotifications?.();
      } catch (err) {
        window.FlowUI.toast(err.message || "Failed to mark all read.", "danger");
      }
    });

    loadNotifications();
  });

  function priorityBadge(priority) {
    switch (priority) {
      case "CRITICAL":
        return '<span class="badge bg-danger">CRITICAL</span>';
      case "HIGH":
        return '<span class="badge bg-warning text-dark">HIGH</span>';
      case "LOW":
        return '<span class="badge bg-secondary">LOW</span>';
      default:
        return '<span class="badge bg-info text-dark">NORMAL</span>';
    }
  }

  function resolveHref(actionUrl) {
    if (!actionUrl || typeof actionUrl !== "string") return null;
    const trimmed = actionUrl.trim();
    if (/^(javascript|data|vbscript|file):/i.test(trimmed) || trimmed.startsWith("//") || /^https?:\/\//i.test(trimmed)) {
      return null;
    }
    const normalized = trimmed.startsWith("/pages/") ? trimmed.replace(/^\/pages\//, "") : trimmed;
    if (!/^[a-zA-Z0-9._/?=&%-]+$/.test(normalized)) {
      return null;
    }
    return normalized;
  }

  async function loadNotifications() {
    const listEl = document.getElementById("ff-notif-page-list");
    const alertEl = document.getElementById("ff-notif-page-alert");
    const infoEl = document.getElementById("ff-notif-page-info");
    if (!listEl) return;

    alertEl?.classList.add("d-none");
    const readVal = document.getElementById("ff-notif-filter-read")?.value;
    const typeVal = document.getElementById("ff-notif-filter-type")?.value;
    const fromVal = document.getElementById("ff-notif-filter-from")?.value;
    const toVal = document.getElementById("ff-notif-filter-to")?.value;
    const searchVal = document.getElementById("ff-notif-filter-search")?.value?.trim();

    const params = { page: currentPage, size: pageSize };
    if (readVal === "unread") params.unreadOnly = true;
    if (readVal === "read") params.unreadOnly = false;
    if (typeVal) params.type = typeVal;
    if (fromVal) params.from = `${fromVal}T00:00:00Z`;
    if (toVal) params.to = `${toVal}T23:59:59Z`;
    if (searchVal) params.search = searchVal;

    try {
      const res = await window.FlowApi.listNotifications(params);
      const pageData = res?.data;
      const items = pageData?.content || [];
      totalPages = pageData?.totalPages || 0;

      if (infoEl) {
        infoEl.textContent = `Page ${currentPage + 1} of ${Math.max(1, totalPages)} (${pageData?.totalElements || 0} total)`;
      }
      document.getElementById("ff-notif-prev").disabled = currentPage <= 0;
      document.getElementById("ff-notif-next").disabled = currentPage + 1 >= totalPages;

      if (items.length === 0) {
        listEl.innerHTML = `<div class="ff-card"><div class="ff-card-body text-center text-muted py-4">No notifications match your filters.</div></div>`;
        return;
      }

      const { escapeHtml } = window.FlowUI;
      listEl.innerHTML = items.map((n) => {
        const href = resolveHref(n.actionUrl);
        return `
          <div class="ff-card ${!n.read ? "border-start border-4 border-teal" : ""}" style="${!n.read ? "border-left-color:#0d9488 !important;" : ""}">
            <div class="ff-card-body d-flex flex-column flex-md-row justify-content-between gap-3">
              <div>
                <div class="d-flex flex-wrap align-items-center gap-2 mb-1">
                  ${!n.read ? '<span class="badge bg-teal" style="background:#0d9488;">UNREAD</span>' : '<span class="badge bg-light text-secondary border">READ</span>'}
                  ${priorityBadge(n.priority)}
                  <span class="badge bg-light text-dark border">${escapeHtml(n.notificationType)}</span>
                  <span class="small text-muted">${escapeHtml(new Date(n.createdAt).toLocaleString())}</span>
                </div>
                <h3 class="h6 fw-bold mb-1">${escapeHtml(n.title)}</h3>
                <p class="mb-2 text-secondary small">${escapeHtml(n.message)}</p>
                ${href ? `<a class="small fw-semibold text-decoration-none" href="${escapeHtml(href)}">Open Related Item →</a>` : ""}
              </div>
              <div class="d-flex align-items-start gap-2 flex-shrink-0">
                ${
                  !n.read
                    ? `<button type="button" class="btn btn-sm btn-outline-primary" data-action="read" data-id="${escapeHtml(n.id)}">Mark Read</button>`
                    : `<button type="button" class="btn btn-sm btn-outline-secondary" data-action="unread" data-id="${escapeHtml(n.id)}">Mark Unread</button>`
                }
                <button type="button" class="btn btn-sm btn-outline-danger" data-action="delete" data-id="${escapeHtml(n.id)}">Delete</button>
              </div>
            </div>
          </div>
        `;
      }).join("");

      listEl.querySelectorAll("button[data-action]").forEach((btn) => {
        btn.addEventListener("click", async () => {
          const id = btn.dataset.id;
          const action = btn.dataset.action;
          try {
            if (action === "read") await window.FlowApi.markNotificationRead(id);
            else if (action === "unread") await window.FlowApi.markNotificationUnread(id);
            else if (action === "delete") await window.FlowApi.deleteNotification(id);
            await loadNotifications();
            window.FlowShell.refreshNotifications?.();
          } catch (err) {
            window.FlowUI.toast(err.message || "Action failed.", "danger");
          }
        });
      });
    } catch (err) {
      if (alertEl) {
        alertEl.textContent = err.message || "Failed to load notifications.";
        alertEl.classList.remove("d-none");
      }
    }
  }
})();
