(() => {
  const charts = {};
  const dismissedInsights = new Set();
  let bottleneckCache = [];

  document.addEventListener("DOMContentLoaded", () => {
    window.FlowShell.init({
      activeId: "analytics",
      pageTitle: "Analytics & BI"
    });

    applyPreset("LAST_30_DAYS");
    loadFilterOptions();

    document.getElementById("an-preset")?.addEventListener("change", (e) => {
      if (e.target.value !== "CUSTOM") {
        applyPreset(e.target.value);
      }
      refreshAll();
    });

    document.getElementById("an-apply-btn")?.addEventListener("click", refreshAll);
    document.getElementById("an-clear-btn")?.addEventListener("click", () => {
      document.getElementById("an-preset").value = "LAST_30_DAYS";
      applyPreset("LAST_30_DAYS");
      ["an-dept", "an-wf", "an-status", "an-priority", "an-sla-status"].forEach((id) => {
        const el = document.getElementById(id);
        if (el) el.value = "";
      });
      document.getElementById("an-groupby").value = "DAY";
      refreshAll();
    });

    document.getElementById("an-bottleneck-search")?.addEventListener("input", renderBottleneckTable);

    document.querySelectorAll("[data-export-type]").forEach((btn) => {
      btn.addEventListener("click", () => exportCsv(btn.dataset.exportType));
    });

    refreshAll();
  });

  function applyPreset(preset) {
    const now = new Date();
    const toDateStr = (d) => d.toISOString().slice(0, 10);
    let start = new Date(now);
    let end = new Date(now);

    switch (preset) {
      case "TODAY":
        break;
      case "LAST_7_DAYS":
        start.setUTCDate(start.getUTCDate() - 7);
        break;
      case "THIS_MONTH":
        start = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), 1));
        break;
      case "PREVIOUS_MONTH":
        start = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() - 1, 1));
        end = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), 0));
        break;
      case "THIS_QUARTER": {
        const qStartMonth = Math.floor(now.getUTCMonth() / 3) * 3;
        start = new Date(Date.UTC(now.getUTCFullYear(), qStartMonth, 1));
        break;
      }
      case "THIS_YEAR":
        start = new Date(Date.UTC(now.getUTCFullYear(), 0, 1));
        break;
      default:
        start.setUTCDate(start.getUTCDate() - 30);
    }

    document.getElementById("an-start").value = toDateStr(start);
    document.getElementById("an-end").value = toDateStr(end);
  }

  function buildParams() {
    const start = document.getElementById("an-start")?.value;
    const end = document.getElementById("an-end")?.value;
    const params = {
      groupBy: document.getElementById("an-groupby")?.value || "DAY"
    };
    if (start) params.startDate = `${start}T00:00:00Z`;
    if (end) params.endDate = `${end}T23:59:59Z`;

    const dept = document.getElementById("an-dept")?.value;
    const wf = document.getElementById("an-wf")?.value;
    const st = document.getElementById("an-status")?.value;
    const prio = document.getElementById("an-priority")?.value;
    const sla = document.getElementById("an-sla-status")?.value;

    if (dept) params.departmentId = dept;
    if (wf) params.workflowId = wf;
    if (st) params.requestStatus = st;
    if (prio) params.priority = prio;
    if (sla) params.slaStatus = sla;
    return params;
  }

  async function loadFilterOptions() {
    try {
      const [deptRes, wfRes] = await Promise.all([
        window.FlowApi.listDepartments({ size: 100 }).catch(() => null),
        window.FlowApi.listWorkflows({ size: 100 }).catch(() => null)
      ]);
      const depts = deptRes?.data?.items || deptRes?.data?.content || [];
      const deptSel = document.getElementById("an-dept");
      depts.forEach((d) => {
        const opt = document.createElement("option");
        opt.value = d.id;
        opt.textContent = d.name;
        deptSel?.appendChild(opt);
      });

      const wfs = wfRes?.data?.items || wfRes?.data?.content || [];
      const wfSel = document.getElementById("an-wf");
      wfs.forEach((w) => {
        const opt = document.createElement("option");
        opt.value = w.id;
        opt.textContent = w.name;
        wfSel?.appendChild(opt);
      });
    } catch {
      // Non-fatal
    }
  }

  async function refreshAll() {
    const loading = document.getElementById("an-loading");
    const alertEl = document.getElementById("an-alert");
    loading?.classList.remove("d-none");
    alertEl?.classList.add("d-none");

    const params = buildParams();
    const user = window.FlowAuth?.getUser();
    const roles = user?.roles || [];
    const isMgrOrAdmin = roles.includes("ADMIN") || roles.includes("MANAGER");

    try {
      const [
        overviewRes,
        insightsRes,
        reqTrendsRes,
        reqStatusRes,
        funnelRes,
        appOverviewRes,
        appTrendsRes,
        bottleneckRes,
        stageRes,
        wfPerfRes,
        slaOverviewRes,
        slaTrendsRes,
        escRes,
        deptPerfRes,
        workloadRes,
        recRes
      ] = await Promise.all([
        window.FlowApi.getAnalyticsOverview(params),
        window.FlowApi.getAnalyticsInsights(params),
        window.FlowApi.getAnalyticsRequestTrends(params),
        window.FlowApi.getAnalyticsStatusDistribution(params),
        window.FlowApi.getAnalyticsRequestFunnel(params),
        window.FlowApi.getAnalyticsApprovalOverview(params),
        window.FlowApi.getAnalyticsApprovalTrends(params),
        window.FlowApi.getAnalyticsBottlenecks(params),
        window.FlowApi.getAnalyticsStagePerformance(params),
        window.FlowApi.getAnalyticsWorkflowPerformance(params),
        window.FlowApi.getAnalyticsSlaOverview(params),
        window.FlowApi.getAnalyticsSlaTrends(params),
        window.FlowApi.getAnalyticsEscalations(params),
        isMgrOrAdmin ? window.FlowApi.getAnalyticsDepartmentPerformance(params).catch(() => null) : Promise.resolve(null),
        isMgrOrAdmin ? window.FlowApi.getAnalyticsWorkloadDistribution(params).catch(() => null) : Promise.resolve(null),
        window.FlowApi.getAnalyticsRecommendations ? window.FlowApi.getAnalyticsRecommendations(params).catch(() => null) : Promise.resolve(null)
      ]);

      renderKpis(overviewRes?.data?.kpis || []);
      renderInsights(insightsRes?.data || []);
      renderRecommendations(recRes?.data || []);
      renderRequestCharts(reqTrendsRes?.data || [], reqStatusRes?.data || [], funnelRes?.data);
      renderApprovalSection(appOverviewRes?.data, appTrendsRes?.data || [], stageRes?.data || [], bottleneckRes?.data || []);
      renderWorkflowAndDeptSection(wfPerfRes?.data || [], deptPerfRes?.data || null, isMgrOrAdmin);
      renderSlaAndWorkloadSection(slaOverviewRes?.data, slaTrendsRes?.data || [], escRes?.data, workloadRes?.data || null, isMgrOrAdmin);
    } catch (err) {
      if (alertEl) {
        alertEl.textContent = err.message || "Failed to load analytics data.";
        alertEl.classList.remove("d-none");
      }
    } finally {
      loading?.classList.add("d-none");
    }
  }

  function renderKpis(kpis) {
    const grid = document.getElementById("an-kpi-grid");
    if (!grid) return;
    const { escapeHtml } = window.FlowUI;
    grid.innerHTML = kpis.map((k) => {
      const arrow = k.trend === "UP" ? "↑" : (k.trend === "DOWN" ? "↓" : "→");
      const deltaText = k.changePercent == null ? "vs prev: N/A" : `${arrow} ${Math.abs(k.changePercent)}% vs prev`;
      const unitSuffix = k.unit === "%" ? "%" : (k.unit === "hrs" ? " hrs" : "");
      return `
        <div class="col-6 col-md-4 col-xl-2">
          <div class="ff-card ff-stat-card h-100" title="${escapeHtml(k.tooltip || "")}">
            <div class="ff-stat-label">${escapeHtml(k.label)}</div>
            <div class="ff-stat-value">${escapeHtml(String(k.value))}${escapeHtml(unitSuffix)}</div>
            <div class="small text-secondary">${escapeHtml(deltaText)}</div>
          </div>
        </div>
      `;
    }).join("");
  }

  function renderRecommendations(recommendations) {
    const listEl = document.getElementById("an-recommendations-list");
    if (!listEl) return;
    const { escapeHtml } = window.FlowUI;
    if (!recommendations || recommendations.length === 0) {
      listEl.innerHTML = `<div class="small text-muted">No optimization recommendations available yet.</div>`;
      return;
    }
    const badgeClass = (sev) => {
      if (sev === "HIGH") return "bg-danger-subtle text-danger";
      if (sev === "MEDIUM") return "bg-warning-subtle text-warning";
      if (sev === "LOW") return "bg-info-subtle text-info";
      return "bg-secondary-subtle text-secondary";
    };
    listEl.innerHTML = recommendations.map((rec) => `
      <div class="p-3 mb-2 border rounded bg-light">
        <div class="d-flex justify-content-between align-items-start gap-2 mb-1">
          <div class="fw-semibold">${escapeHtml(rec.title)}</div>
          <span class="badge ${badgeClass(rec.severity)}">${escapeHtml(rec.severity || "INFO")}</span>
        </div>
        <div class="small text-secondary mb-1">${escapeHtml(rec.explanation)}</div>
        <div class="small"><strong>Suggested Action:</strong> ${escapeHtml(rec.suggestedAction)}</div>
      </div>
    `).join("");
  }

  function renderInsights(insights) {
    const listEl = document.getElementById("an-insights-list");
    if (!listEl) return;
    const visible = insights.filter((i) => !dismissedInsights.has(i.id));
    if (visible.length === 0) {
      listEl.innerHTML = `<div class="small text-muted">No notable anomalies or bottlenecks detected for the selected filters.</div>`;
      return;
    }
    const { escapeHtml } = window.FlowUI;
    listEl.innerHTML = `<div class="d-flex flex-column gap-2">${visible.map((i) => {
      const badgeClass = i.severity === "CRITICAL" ? "bg-danger"
        : (i.severity === "WARNING" ? "bg-warning text-dark"
          : (i.severity === "POSITIVE" ? "bg-success" : "bg-info text-dark"));
      return `
        <div class="p-2 border rounded d-flex justify-content-between align-items-start gap-2">
          <div>
            <span class="badge ${badgeClass} me-2">${escapeHtml(i.severity)}</span>
            <strong class="small">${escapeHtml(i.title)}</strong>
            <div class="small text-secondary mt-1">${escapeHtml(i.description)}</div>
          </div>
          <div class="d-flex align-items-center gap-2 flex-shrink-0">
            <span class="badge bg-light text-dark border">${escapeHtml(i.metricLabel)}: ${escapeHtml(i.metricValue)}</span>
            <button type="button" class="btn-close btn-sm" aria-label="Dismiss" data-dismiss-insight="${escapeHtml(i.id)}"></button>
          </div>
        </div>
      `;
    }).join("")}</div>`;

    listEl.querySelectorAll("[data-dismiss-insight]").forEach((btn) => {
      btn.addEventListener("click", () => {
        dismissedInsights.add(btn.dataset.dismissInsight);
        renderInsights(insights);
      });
    });
  }

  function renderChart(id, config) {
    if (charts[id]) {
      charts[id].destroy();
    }
    const ctx = document.getElementById(id);
    if (!ctx || typeof Chart === "undefined") return;
    charts[id] = new Chart(ctx, config);
  }

  function renderRequestCharts(trends, statusDist, funnel) {
    renderChart("chart-req-trends", {
      type: "line",
      data: {
        labels: trends.map((t) => t.bucket),
        datasets: [
          { label: "Submitted", data: trends.map((t) => t.submitted), borderColor: "#0d9488", tension: 0.25 },
          { label: "Completed", data: trends.map((t) => t.completed), borderColor: "#16a34a", tension: 0.25 },
          { label: "Rejected", data: trends.map((t) => t.rejected), borderColor: "#dc2626", tension: 0.25 },
          { label: "Cancelled", data: trends.map((t) => t.cancelled), borderColor: "#64748b", tension: 0.25 }
        ]
      },
      options: { responsive: true, plugins: { legend: { position: "bottom" } } }
    });

    renderChart("chart-req-status", {
      type: "doughnut",
      data: {
        labels: statusDist.map((s) => s.status),
        datasets: [{
          data: statusDist.map((s) => s.count),
          backgroundColor: ["#0d9488", "#0284c7", "#f59e0b", "#16a34a", "#dc2626", "#64748b", "#8b5cf6", "#ea580c"]
        }]
      },
      options: { responsive: true, plugins: { legend: { position: "bottom" } } }
    });

    const stages = funnel?.stages || [];
    const summaryEl = document.getElementById("an-funnel-summary");
    if (summaryEl && funnel) {
      summaryEl.textContent = `Completion Rate: ${funnel.overallCompletionRate}% • Rejection Rate: ${funnel.rejectionRate}% (${funnel.totalSubmitted} submitted)`;
    }
    renderChart("chart-req-funnel", {
      type: "bar",
      data: {
        labels: stages.map((s) => `${s.stage} (${s.conversionPercent}%)`),
        datasets: [{
          label: "Requests",
          data: stages.map((s) => s.count),
          backgroundColor: ["#0284c7", "#f59e0b", "#0d9488", "#16a34a"]
        }]
      },
      options: { indexAxis: "y", responsive: true, plugins: { legend: { display: false } } }
    });
  }

  function renderApprovalSection(overview, trends, stages, bottlenecks) {
    const kpiRow = document.getElementById("an-approval-kpis");
    if (kpiRow && overview) {
      kpiRow.innerHTML = [
        ["Total Decisions", overview.totalProcessed],
        ["Approval Rate", `${overview.approvalRate}%`],
        ["Median Approval", `${overview.medianApprovalHours} hrs`],
        ["Longest Pending", `${overview.longestPendingHours} hrs`]
      ].map(([lbl, val]) => `
        <div class="col-6 col-md-3">
          <div class="ff-card ff-stat-card"><div class="ff-stat-label">${lbl}</div><div class="ff-stat-value">${val}</div></div>
        </div>
      `).join("");
    }

    renderChart("chart-app-trends", {
      type: "bar",
      data: {
        labels: trends.map((t) => t.bucket),
        datasets: [
          { label: "Approved", data: trends.map((t) => t.approved), backgroundColor: "#16a34a" },
          { label: "Rejected", data: trends.map((t) => t.rejected), backgroundColor: "#dc2626" },
          { label: "Sent Back", data: trends.map((t) => t.sentBack), backgroundColor: "#f59e0b" }
        ]
      },
      options: { responsive: true, plugins: { legend: { position: "bottom" } } }
    });

    renderChart("chart-app-stages", {
      type: "bar",
      data: {
        labels: stages.slice(0, 8).map((s) => `${s.stepName} (${s.workflowName})`),
        datasets: [{ label: "Avg Hours", data: stages.slice(0, 8).map((s) => s.avgHours), backgroundColor: "#0d9488" }]
      },
      options: { indexAxis: "y", responsive: true, plugins: { legend: { display: false } } }
    });

    bottleneckCache = bottlenecks;
    renderBottleneckTable();
  }

  function renderBottleneckTable() {
    const tbody = document.getElementById("an-bottleneck-tbody");
    if (!tbody) return;
    const q = (document.getElementById("an-bottleneck-search")?.value || "").trim().toLowerCase();
    const rows = bottleneckCache.filter((b) =>
      !q || b.workflowName.toLowerCase().includes(q) || b.stepName.toLowerCase().includes(q)
    );
    if (rows.length === 0) {
      tbody.innerHTML = `<tr><td colspan="7" class="text-center text-muted py-3">No bottlenecks recorded.</td></tr>`;
      return;
    }
    const { escapeHtml } = window.FlowUI;
    tbody.innerHTML = rows.map((b) => `
      <tr>
        <td class="small fw-semibold"><a href="workflows.html" class="text-decoration-none">${escapeHtml(b.workflowName)}</a></td>
        <td class="small">${escapeHtml(b.stepName)}</td>
        <td class="small">${escapeHtml(b.departmentName)}</td>
        <td class="small">${b.avgWaitingHours}</td>
        <td class="small">${b.pendingCount}</td>
        <td class="small text-danger fw-semibold">${b.breachCount}</td>
        <td class="small">${b.sampleSize}${b.lowSampleWarning ? ' <span class="badge bg-light text-secondary border">Low sample</span>' : ""}</td>
      </tr>
    `).join("");
  }

  function renderWorkflowAndDeptSection(workflows, depts, isMgrOrAdmin) {
    renderChart("chart-wf-compare", {
      type: "bar",
      data: {
        labels: workflows.slice(0, 8).map((w) => w.workflowName),
        datasets: [
          { label: "Total Executions", data: workflows.slice(0, 8).map((w) => w.totalExecutions), backgroundColor: "#0284c7" },
          { label: "Completion %", data: workflows.slice(0, 8).map((w) => w.completionRate), backgroundColor: "#0d9488" }
        ]
      },
      options: { responsive: true, plugins: { legend: { position: "bottom" } } }
    });

    const wfTbody = document.getElementById("an-wf-tbody");
    const { escapeHtml } = window.FlowUI;
    if (wfTbody) {
      wfTbody.innerHTML = workflows.length === 0
        ? `<tr><td colspan="8" class="text-center text-muted py-3">No workflow executions found.</td></tr>`
        : workflows.map((w) => `
          <tr>
            <td class="small fw-semibold">${escapeHtml(w.workflowName)}</td>
            <td class="small">${w.totalExecutions}</td>
            <td class="small">${w.completedExecutions}</td>
            <td class="small text-danger">${w.rejectedExecutions}</td>
            <td class="small">${w.runningExecutions}</td>
            <td class="small">${w.avgCompletionHours}</td>
            <td class="small">${w.slaComplianceRate}%</td>
            <td class="small">${w.completionRate}%</td>
          </tr>
        `).join("");
    }

    const deptCard = document.getElementById("an-dept-card");
    if (!isMgrOrAdmin || !depts) {
      deptCard?.classList.add("d-none");
      return;
    }
    deptCard?.classList.remove("d-none");

    renderChart("chart-dept-compare", {
      type: "bar",
      data: {
        labels: depts.map((d) => d.departmentName),
        datasets: [
          { label: "Total Requests", data: depts.map((d) => d.totalRequests), backgroundColor: "#0d9488" },
          { label: "SLA Breaches", data: depts.map((d) => d.slaBreaches), backgroundColor: "#dc2626" }
        ]
      },
      options: { responsive: true, plugins: { legend: { position: "bottom" } } }
    });

    const deptTbody = document.getElementById("an-dept-tbody");
    if (deptTbody) {
      deptTbody.innerHTML = depts.length === 0
        ? `<tr><td colspan="8" class="text-center text-muted py-3">No department activity recorded.</td></tr>`
        : depts.map((d) => `
          <tr>
            <td class="small fw-semibold">${escapeHtml(d.departmentName)}</td>
            <td class="small">${d.totalRequests} <span class="text-muted">(n=${d.sampleSize})</span></td>
            <td class="small">${d.awaitingApproval}</td>
            <td class="small">${d.completedRequests}</td>
            <td class="small text-danger">${d.rejectedRequests}</td>
            <td class="small">${d.avgProcessingHours}</td>
            <td class="small">${d.slaComplianceRate}%</td>
            <td class="small text-danger">${d.slaBreaches}</td>
          </tr>
        `).join("");
    }
  }

  function renderSlaAndWorkloadSection(slaOverview, slaTrends, escalations, workload, isMgrOrAdmin) {
    renderChart("chart-sla-trend", {
      type: "line",
      data: {
        labels: slaTrends.map((t) => t.bucket),
        datasets: [{ label: "Compliance %", data: slaTrends.map((t) => t.complianceRate), borderColor: "#0d9488", tension: 0.25 }]
      },
      options: { responsive: true, scales: { y: { min: 0, max: 100 } } }
    });

    const statusDist = slaOverview?.statusDistribution || [];
    renderChart("chart-sla-status", {
      type: "doughnut",
      data: {
        labels: statusDist.map((s) => s.status),
        datasets: [{ data: statusDist.map((s) => s.count), backgroundColor: ["#16a34a", "#f59e0b", "#dc2626", "#64748b", "#0d9488", "#94a3b8"] }]
      },
      options: { responsive: true, plugins: { legend: { position: "bottom" } } }
    });

    const byLevel = escalations?.byLevel || [];
    renderChart("chart-sla-esc", {
      type: "bar",
      data: {
        labels: byLevel.map((l) => l.label),
        datasets: [{ label: "Escalations", data: byLevel.map((l) => l.count), backgroundColor: "#dc2626" }]
      },
      options: { responsive: true, plugins: { legend: { display: false } } }
    });

    const wlCard = document.getElementById("an-workload-card");
    if (!isMgrOrAdmin || !workload) {
      wlCard?.classList.add("d-none");
      return;
    }
    wlCard?.classList.remove("d-none");

    const wlSummary = document.getElementById("an-workload-summary");
    if (wlSummary) {
      wlSummary.textContent = `Unassigned Tasks: ${workload.unassignedTasks} (Role Queue: ${workload.roleQueueTasks}) • High Load Users: ${workload.overloadedCount}`;
    }

    const users = workload.users || [];
    renderChart("chart-workload", {
      type: "bar",
      data: {
        labels: users.slice(0, 10).map((u) => u.fullName),
        datasets: [
          { label: "Pending", data: users.slice(0, 10).map((u) => u.pendingCount), backgroundColor: "#f59e0b" },
          { label: "Completed", data: users.slice(0, 10).map((u) => u.completedCount), backgroundColor: "#0d9488" },
          { label: "Overdue", data: users.slice(0, 10).map((u) => u.overdueCount), backgroundColor: "#dc2626" }
        ]
      },
      options: { responsive: true, plugins: { legend: { position: "bottom" } } }
    });

    const wlTbody = document.getElementById("an-workload-tbody");
    const { escapeHtml } = window.FlowUI;
    if (wlTbody) {
      wlTbody.innerHTML = users.length === 0
        ? `<tr><td colspan="9" class="text-center text-muted py-3">No user task workload data.</td></tr>`
        : users.map((u) => `
          <tr>
            <td class="small fw-semibold">${escapeHtml(u.fullName)}</td>
            <td class="small">${escapeHtml(u.departmentName)}</td>
            <td class="small">${u.assignedCount}</td>
            <td class="small">${u.completedCount}</td>
            <td class="small">${u.pendingCount}</td>
            <td class="small text-danger">${u.overdueCount}</td>
            <td class="small">${u.avgProcessingHours}</td>
            <td class="small">${u.slaComplianceRate}%</td>
            <td><span class="badge ${u.workloadStatus === "HIGH" ? "bg-danger" : (u.workloadStatus === "LOW" ? "bg-secondary" : "bg-success")}">${escapeHtml(u.workloadStatus)}</span></td>
          </tr>
        `).join("");
    }
  }

  async function exportCsv(reportType) {
    try {
      const blob = await window.FlowApi.downloadAnalyticsCsv(reportType, buildParams());
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = `flowforge-analytics-${reportType}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      window.FlowUI.toast(`Exported ${reportType} analytics CSV.`, "success");
    } catch (err) {
      window.FlowUI.toast(err.message || "Failed to export analytics report.", "danger");
    }
  }

  document.getElementById("an-ai-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const input = document.getElementById("an-ai-question");
    const btn = document.getElementById("an-ai-ask-btn");
    const resultEl = document.getElementById("an-ai-result");
    const question = (input?.value || "").trim() || "Summarize key bottlenecks, SLA compliance, and workload balance.";
    if (!resultEl || !btn) return;

    btn.disabled = true;
    btn.textContent = "Analyzing...";
    resultEl.classList.remove("d-none");
    resultEl.innerHTML = '<div class="small text-muted">Analyzing live analytics metrics...</div>';

    try {
      const p = buildParams();
      const res = await window.FlowApi.aiAnalyticsInsights({
        question,
        fromDate: p.fromDate || null,
        toDate: p.toDate || null,
        departmentId: p.departmentId || null,
        workflowId: p.workflowId || null
      });
      const d = res.data;
      resultEl.innerHTML = `
        <div class="border rounded p-3 bg-light">
          <div class="d-flex justify-content-between align-items-center mb-2">
            <strong class="small">AI Analytics Insight</strong>
            <span class="ff-badge ${d.mockMode ? "ff-badge-warning" : "ff-badge-blue"}">
              ${escapeHtml(d.mockMode ? "Mock Dev Mode" : `${d.provider || "AI"} • ${d.model || ""}`)}
            </span>
          </div>
          <p class="small mb-2">${escapeHtml(d.executiveSummary || "")}</p>
          ${(d.findings || []).length ? `<div class="small fw-semibold mb-1">Findings</div><ul class="small mb-2">${d.findings.map((h) => `<li>${escapeHtml(h)}</li>`).join("")}</ul>` : ""}
          ${(d.recommendations || []).length ? `<div class="small fw-semibold mb-1">Recommendations</div><ul class="small mb-0">${d.recommendations.map((r) => `<li>${escapeHtml(r)}</li>`).join("")}</ul>` : ""}
        </div>
      `;
    } catch (err) {
      resultEl.innerHTML = `<div class="small text-danger">${escapeHtml(err.message || "Could not generate AI analytics insights.")}</div>`;
    } finally {
      btn.disabled = false;
      btn.textContent = "Ask AI";
    }
  });
})();
