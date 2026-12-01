(() => {
  let currentPage = 0;
  const pageSize = 20;
  let totalPages = 0;
  let loadedRows = [];

  document.addEventListener("DOMContentLoaded", () => {
    window.FlowShell.init({
      activeId: "audit",
      pageTitle: "Audit Logs",
      onSearch: (val) => {
        const input = document.getElementById("ff-audit-filter-search");
        if (input) input.value = val;
        currentPage = 0;
        loadAuditLogs();
      }
    });

    const user = window.FlowAuth?.getUser();
    if (!(user?.roles || []).includes("ADMIN")) {
      const alertEl = document.getElementById("ff-audit-alert");
      if (alertEl) {
        alertEl.textContent = "Administrator privileges are required to view Audit Logs.";
        alertEl.classList.remove("d-none");
      }
      return;
    }

    ["ff-audit-filter-entity", "ff-audit-filter-outcome", "ff-audit-filter-from", "ff-audit-filter-to"].forEach((id) => {
      document.getElementById(id)?.addEventListener("change", () => {
        currentPage = 0;
        loadAuditLogs();
      });
    });

    ["ff-audit-filter-action", "ff-audit-filter-search"].forEach((id) => {
      document.getElementById(id)?.addEventListener("input", () => {
        currentPage = 0;
        loadAuditLogs();
      });
    });

    document.getElementById("ff-audit-prev")?.addEventListener("click", () => {
      if (currentPage > 0) {
        currentPage--;
        loadAuditLogs();
      }
    });

    document.getElementById("ff-audit-next")?.addEventListener("click", () => {
      if (currentPage + 1 < totalPages) {
        currentPage++;
        loadAuditLogs();
      }
    });

    document.getElementById("ff-audit-verify-btn")?.addEventListener("click", verifyIntegrity);
    document.getElementById("ff-audit-export-btn")?.addEventListener("click", exportCsv);

    loadStats();
    loadAuditLogs();
  });

  function collectFilterParams() {
    const entityType = document.getElementById("ff-audit-filter-entity")?.value;
    const outcome = document.getElementById("ff-audit-filter-outcome")?.value;
    const action = document.getElementById("ff-audit-filter-action")?.value?.trim();
    const fromVal = document.getElementById("ff-audit-filter-from")?.value;
    const toVal = document.getElementById("ff-audit-filter-to")?.value;
    const search = document.getElementById("ff-audit-filter-search")?.value?.trim();

    const params = {};
    if (entityType) params.entityType = entityType;
    if (outcome) params.outcome = outcome;
    if (action) params.action = action;
    if (fromVal) params.from = `${fromVal}T00:00:00Z`;
    if (toVal) params.to = `${toVal}T23:59:59Z`;
    if (search) params.search = search;
    return params;
  }

  async function loadStats() {
    try {
      const res = await window.FlowApi.getAuditStatistics();
      const s = res?.data || {};
      document.getElementById("ff-audit-kpi-total").textContent = String(s.totalEvents ?? 0);
      document.getElementById("ff-audit-kpi-today").textContent = String(s.eventsToday ?? 0);
      document.getElementById("ff-audit-kpi-failed").textContent = String(s.failedEvents ?? 0);
      document.getElementById("ff-audit-kpi-denied").textContent = String(s.deniedEvents ?? 0);
    } catch {
      // Ignore stats failure if table error shows
    }
  }

  function outcomeBadge(outcome) {
    if (outcome === "FAILURE") return '<span class="badge bg-danger">FAILURE</span>';
    if (outcome === "DENIED") return '<span class="badge bg-warning text-dark">DENIED</span>';
    return '<span class="badge bg-success">SUCCESS</span>';
  }

  async function loadAuditLogs() {
    const tbody = document.getElementById("ff-audit-tbody");
    const alertEl = document.getElementById("ff-audit-alert");
    const infoEl = document.getElementById("ff-audit-page-info");
    if (!tbody) return;
    alertEl?.classList.add("d-none");

    try {
      const params = { ...collectFilterParams(), page: currentPage, size: pageSize };
      const res = await window.FlowApi.listAuditLogs(params);
      const pageData = res?.data;
      loadedRows = pageData?.content || [];
      totalPages = pageData?.totalPages || 0;

      if (infoEl) {
        infoEl.textContent = `Page ${currentPage + 1} of ${Math.max(1, totalPages)} (${pageData?.totalElements || 0} records)`;
      }
      document.getElementById("ff-audit-prev").disabled = currentPage <= 0;
      document.getElementById("ff-audit-next").disabled = currentPage + 1 >= totalPages;

      if (loadedRows.length === 0) {
        tbody.innerHTML = `<tr><td colspan="7" class="text-center text-muted py-4">No audit records match your filters.</td></tr>`;
        return;
      }

      const { escapeHtml } = window.FlowUI;
      tbody.innerHTML = loadedRows.map((r, idx) => `
        <tr style="cursor:pointer;" data-row-idx="${idx}">
          <td class="small text-muted">${r.sequenceNumber}</td>
          <td class="small">${escapeHtml(new Date(r.createdAt).toLocaleString())}</td>
          <td>
            <div class="small fw-semibold">${escapeHtml(r.actorName || "SYSTEM")}</div>
            <div class="text-muted" style="font-size:0.72rem;">${escapeHtml(r.actorRole || "")}</div>
          </td>
          <td><span class="badge bg-light text-dark border">${escapeHtml(r.action)}</span></td>
          <td>
            <div class="small fw-semibold">${escapeHtml(r.entityType)}</div>
            <div class="text-muted" style="font-size:0.75rem;">${escapeHtml(r.entityDisplay || r.entityId || "")}</div>
          </td>
          <td>${outcomeBadge(r.outcome)}</td>
          <td class="small text-secondary">${escapeHtml(r.reason || "View details →")}</td>
        </tr>
      `).join("");

      tbody.querySelectorAll("tr[data-row-idx]").forEach((tr) => {
        tr.addEventListener("click", () => openDetailModal(loadedRows[Number(tr.dataset.rowIdx)]));
      });
    } catch (err) {
      if (alertEl) {
        alertEl.textContent = err.message || "Failed to load audit logs.";
        alertEl.classList.remove("d-none");
      }
    }
  }

  function openDetailModal(entry) {
    if (!entry) return;
    const { escapeHtml } = window.FlowUI;
    window.FlowUI.openModal({
      title: `Audit #${entry.sequenceNumber} — ${entry.action}`,
      bodyHtml: `
        <dl class="row small mb-0">
          <dt class="col-sm-4">Timestamp</dt><dd class="col-sm-8">${escapeHtml(entry.createdAt)}</dd>
          <dt class="col-sm-4">Actor</dt><dd class="col-sm-8">${escapeHtml(entry.actorName || "SYSTEM")} (${escapeHtml(entry.actorRole || "—")})</dd>
          <dt class="col-sm-4">Entity</dt><dd class="col-sm-8">${escapeHtml(entry.entityType)} / ${escapeHtml(entry.entityDisplay || entry.entityId || "—")}</dd>
          <dt class="col-sm-4">Outcome</dt><dd class="col-sm-8">${escapeHtml(entry.outcome)}</dd>
          <dt class="col-sm-4">Department</dt><dd class="col-sm-8">${escapeHtml(entry.departmentName || "—")}</dd>
          <dt class="col-sm-4">IP / Correlation</dt><dd class="col-sm-8">${escapeHtml(entry.ipAddress || "—")} / ${escapeHtml(entry.correlationId || "—")}</dd>
          <dt class="col-sm-4">Reason</dt><dd class="col-sm-8">${escapeHtml(entry.reason || "—")}</dd>
          <dt class="col-sm-4">Previous State</dt><dd class="col-sm-8"><code>${escapeHtml(entry.previousState || "—")}</code></dd>
          <dt class="col-sm-4">New State</dt><dd class="col-sm-8"><code>${escapeHtml(entry.newState || "—")}</code></dd>
          <dt class="col-sm-4">Record Hash</dt><dd class="col-sm-8 text-break"><code>${escapeHtml(entry.recordHash)}</code></dd>
          <dt class="col-sm-4">Previous Hash</dt><dd class="col-sm-8 text-break"><code>${escapeHtml(entry.previousHash || "GENESIS")}</code></dd>
        </dl>
      `,
      confirmLabel: "Close",
      onConfirm: (modal) => modal.hide()
    });
  }

  async function verifyIntegrity() {
    const banner = document.getElementById("ff-audit-integrity-banner");
    try {
      const res = await window.FlowApi.verifyAuditIntegrity();
      const report = res?.data;
      if (banner) {
        banner.className = `alert ${report?.valid ? "alert-success" : "alert-danger"}`;
        banner.textContent = report?.message || "Integrity check completed.";
        banner.classList.remove("d-none");
      }
    } catch (err) {
      window.FlowUI.toast(err.message || "Integrity verification failed.", "danger");
    }
  }

  async function exportCsv() {
    try {
      const blob = await window.FlowApi.downloadAuditLogsCsv(collectFilterParams());
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = "flowforge-audit-logs.csv";
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      window.FlowUI.toast("Audit log CSV exported.", "success");
    } catch (err) {
      window.FlowUI.toast(err.message || "CSV export failed.", "danger");
    }
  }
})();
