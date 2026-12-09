/**
 * FlowForge Centralized API Client (Phase 4)
 * Automatically attaches JWT Bearer tokens and normalizes backend ApiResponse errors.
 */
window.FlowApi = (() => {
  class ApiError extends Error {
    constructor(message, status, errorCode = null, fieldErrors = null, data = null) {
      super(message);
      this.name = "ApiError";
      this.status = status;
      this.errorCode = errorCode;
      this.fieldErrors = fieldErrors;
      this.data = data;
    }
  }

  function buildQueryString(params = {}) {
    const searchParams = new URLSearchParams();
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== null && String(value).trim() !== "") {
        searchParams.set(key, String(value).trim());
      }
    });
    const qs = searchParams.toString();
    return qs ? `?${qs}` : "";
  }

  async function request(path, options = {}) {
    const baseUrl = window.FlowConfig?.apiBaseUrl;
    if (!baseUrl) {
      throw new Error("API base URL is not configured");
    }
    const url = `${baseUrl}${path}`;

    const headers = {
      Accept: "application/json",
      ...(options.body ? { "Content-Type": "application/json" } : {}),
      ...(options.headers || {})
    };

    if (!options.skipAuth && window.FlowAuth) {
      const token = window.FlowAuth.getToken();
      if (token) {
        headers.Authorization = `Bearer ${token}`;
      }
    }

    const response = await fetch(url, {
      ...options,
      headers
    });

    const contentType = response.headers.get("content-type") || "";
    const payload = contentType.includes("application/json")
      ? await response.json()
      : null;

    if (!response.ok) {
      if (response.status === 401 && !options.skipAuth && window.FlowAuth) {
        window.FlowAuth.clearSession();
        const isAuthPage =
          window.location.pathname.endsWith("/login.html") ||
          window.location.pathname.endsWith("/register.html") ||
          window.location.pathname.endsWith("/accept-invite.html");
        if (!isAuthPage) {
          window.location.replace("login.html?expired=1");
        }
      }
      const errorMessage = payload?.message || `Request failed with status ${response.status}`;
      throw new ApiError(errorMessage, response.status, payload?.errorCode, payload?.fieldErrors, payload?.data);
    }

    return payload;
  }

  function checkHealth() {
    return request("/health", { method: "GET", skipAuth: true });
  }

  function register(body) {
    return request("/auth/register", {
      method: "POST",
      body: JSON.stringify(body),
      skipAuth: true
    });
  }

  function bootstrapAdmin(body, bootstrapSecret) {
    const headers = {};
    if (bootstrapSecret && bootstrapSecret.trim()) {
      headers["X-Bootstrap-Secret"] = bootstrapSecret.trim();
    }
    return request("/auth/bootstrap-admin", {
      method: "POST",
      headers,
      body: JSON.stringify(body),
      skipAuth: true
    });
  }

  function login(body) {
    return request("/auth/login", {
      method: "POST",
      body: JSON.stringify(body),
      skipAuth: true
    });
  }

  function logout() {
    return request("/auth/logout", { method: "POST" });
  }

  // User Profile & Management
  function getCurrentUser() {
    return request("/users/me", { method: "GET" });
  }

  function updateCurrentUser(body) {
    return request("/users/me", {
      method: "PUT",
      body: JSON.stringify(body)
    });
  }

  function listUsers(params = {}) {
    return request(`/users${buildQueryString(params)}`, { method: "GET" });
  }

  function getUser(id) {
    return request(`/users/${encodeURIComponent(id)}`, { method: "GET" });
  }

  function updateUser(id, body) {
    return request(`/users/${encodeURIComponent(id)}`, {
      method: "PUT",
      body: JSON.stringify(body)
    });
  }

  function updateUserStatus(id, active) {
    return request(`/users/${encodeURIComponent(id)}/status`, {
      method: "PATCH",
      body: JSON.stringify({ active })
    });
  }

  function assignUserDepartment(id, departmentId) {
    return request(`/users/${encodeURIComponent(id)}/department`, {
      method: "PATCH",
      body: JSON.stringify({ departmentId: departmentId || null })
    });
  }

  function updateUserRoles(id, roles) {
    return request(`/users/${encodeURIComponent(id)}/roles`, {
      method: "PATCH",
      body: JSON.stringify({ roles })
    });
  }

  // Organizations
  function getMyOrganization() {
    return request("/organizations/me", { method: "GET" });
  }

  function getMyOrganizationDashboard() {
    return request("/organizations/me/dashboard", { method: "GET" });
  }

  function getOrganization(id) {
    return request(`/organizations/${encodeURIComponent(id)}`, { method: "GET" });
  }

  function createOrganization(body) {
    return request("/organizations", {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function updateOrganization(id, body) {
    return request(`/organizations/${encodeURIComponent(id)}`, {
      method: "PUT",
      body: JSON.stringify(body)
    });
  }

  // Departments
  function listDepartments(params = {}) {
    return request(`/departments${buildQueryString(params)}`, { method: "GET" });
  }

  function getDepartment(id) {
    return request(`/departments/${encodeURIComponent(id)}`, { method: "GET" });
  }

  function createDepartment(body) {
    return request("/departments", {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function updateDepartment(id, body) {
    return request(`/departments/${encodeURIComponent(id)}`, {
      method: "PUT",
      body: JSON.stringify(body)
    });
  }

  function updateDepartmentStatus(id, status) {
    return request(`/departments/${encodeURIComponent(id)}/status`, {
      method: "PATCH",
      body: JSON.stringify({ status })
    });
  }

  function getDepartmentUsers(id) {
    return request(`/departments/${encodeURIComponent(id)}/users`, { method: "GET" });
  }

  function getDepartmentStats(id) {
    return request(`/departments/${encodeURIComponent(id)}/stats`, { method: "GET" });
  }

  // Invitations
  function createInvitation(body) {
    return request("/invitations", {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function listInvitations(params = {}) {
    return request(`/invitations${buildQueryString(params)}`, { method: "GET" });
  }

  function validateInvitation(token) {
    return request(`/invitations/validate${buildQueryString({ token })}`, {
      method: "GET",
      skipAuth: true
    });
  }

  function acceptInvitation(body) {
    return request("/invitations/accept", {
      method: "POST",
      body: JSON.stringify(body),
      skipAuth: true
    });
  }

  function revokeInvitation(id) {
    return request(`/invitations/${encodeURIComponent(id)}`, { method: "DELETE" });
  }

  // Workflows & Templates (Phase 5)
  function getWorkflowDashboard() {
    return request("/workflows/dashboard", { method: "GET" });
  }

  function listWorkflows(params = {}) {
    return request(`/workflows${buildQueryString(params)}`, { method: "GET" });
  }

  function getWorkflow(id) {
    return request(`/workflows/${encodeURIComponent(id)}`, { method: "GET" });
  }

  function createWorkflow(body) {
    return request("/workflows", {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function updateWorkflow(id, body) {
    return request(`/workflows/${encodeURIComponent(id)}`, {
      method: "PUT",
      body: JSON.stringify(body)
    });
  }

  function deleteWorkflow(id) {
    return request(`/workflows/${encodeURIComponent(id)}`, { method: "DELETE" });
  }

  function updateWorkflowStatus(id, status) {
    return request(`/workflows/${encodeURIComponent(id)}/status`, {
      method: "PATCH",
      body: JSON.stringify({ status })
    });
  }

  function validateWorkflow(id) {
    return request(`/workflows/${encodeURIComponent(id)}/validate`, { method: "POST" });
  }

  function publishWorkflow(id) {
    return request(`/workflows/${encodeURIComponent(id)}/publish`, { method: "POST" });
  }

  function duplicateWorkflow(id) {
    return request(`/workflows/${encodeURIComponent(id)}/duplicate`, { method: "POST" });
  }

  function listWorkflowVersions(id) {
    return request(`/workflows/${encodeURIComponent(id)}/versions`, { method: "GET" });
  }

  function compareWorkflowVersions(id, fromVersion, toVersion) {
    const qs = new URLSearchParams({ fromVersion: String(fromVersion), toVersion: String(toVersion) }).toString();
    return request(`/workflows/${encodeURIComponent(id)}/versions/compare?${qs}`, { method: "GET" });
  }

  function rollbackWorkflowVersion(id, versionNumber) {
    return request(`/workflows/${encodeURIComponent(id)}/versions/${encodeURIComponent(versionNumber)}/rollback`, {
      method: "POST"
    });
  }

  function listWorkflowTemplates(params = {}) {
    return request(`/workflow-templates${buildQueryString(params)}`, { method: "GET" });
  }

  function getWorkflowTemplate(id) {
    return request(`/workflow-templates/${encodeURIComponent(id)}`, { method: "GET" });
  }

  function createWorkflowTemplate(body) {
    return request("/workflow-templates", {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function deleteWorkflowTemplate(id) {
    return request(`/workflow-templates/${encodeURIComponent(id)}`, { method: "DELETE" });
  }

  function createWorkflowFromTemplate(templateId) {
    return request(`/workflows/from-template/${encodeURIComponent(templateId)}`, { method: "POST" });
  }

  // Workflow Execution Engine (Phase 6)
  function startWorkflowInstance(body) {
    return request("/workflow-instances", {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function listWorkflowInstances(params = {}) {
    return request(`/workflow-instances${buildQueryString(params)}`, { method: "GET" });
  }

  function getWorkflowInstance(id) {
    return request(`/workflow-instances/${encodeURIComponent(id)}`, { method: "GET" });
  }

  function getWorkflowInstanceHistory(id) {
    return request(`/workflow-instances/${encodeURIComponent(id)}/history`, { method: "GET" });
  }

  function getWorkflowInstanceCurrentStep(id) {
    return request(`/workflow-instances/${encodeURIComponent(id)}/current-step`, { method: "GET" });
  }

  function cancelWorkflowInstance(id, reason = null) {
    return request(`/workflow-instances/${encodeURIComponent(id)}/cancel`, {
      method: "POST",
      body: JSON.stringify({ reason })
    });
  }

  function listInstancesForWorkflow(workflowId, params = {}) {
    return request(`/workflows/${encodeURIComponent(workflowId)}/instances${buildQueryString(params)}`, {
      method: "GET"
    });
  }

  // Requests (Phase 7)
  function createRequest(body) {
    return request("/requests", {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function listRequests(params = {}) {
    return request(`/requests${buildQueryString(params)}`, { method: "GET" });
  }

  function getRequestStats(orgWide = false) {
    return request(`/requests/stats${buildQueryString({ orgWide })}`, { method: "GET" });
  }

  function getRequest(id) {
    return request(`/requests/${encodeURIComponent(id)}`, { method: "GET" });
  }

  function updateRequestDraft(id, body) {
    return request(`/requests/${encodeURIComponent(id)}`, {
      method: "PUT",
      body: JSON.stringify(body)
    });
  }

  function deleteRequestDraft(id) {
    return request(`/requests/${encodeURIComponent(id)}`, { method: "DELETE" });
  }

  function submitRequestDraft(id) {
    return request(`/requests/${encodeURIComponent(id)}/submit`, { method: "POST" });
  }

  function cancelRequest(id, reason = null) {
    return request(`/requests/${encodeURIComponent(id)}/cancel`, {
      method: "POST",
      body: JSON.stringify({ reason })
    });
  }

  function addRequestComment(id, body) {
    return request(`/requests/${encodeURIComponent(id)}/comments`, {
      method: "POST",
      body: JSON.stringify({ body })
    });
  }

  function updateRequestComment(id, commentId, body) {
    return request(`/requests/${encodeURIComponent(id)}/comments/${encodeURIComponent(commentId)}`, {
      method: "PUT",
      body: JSON.stringify({ body })
    });
  }

  // Document Attachments (Phase 16E)
  function listRequestAttachments(requestId) {
    return request(`/requests/${encodeURIComponent(requestId)}/attachments`, { method: "GET" });
  }

  async function uploadRequestAttachment(requestId, file) {
    const baseUrl = window.FlowConfig?.apiBaseUrl;
    const token = window.FlowAuth?.getToken?.();
    const formData = new FormData();
    formData.append("file", file);
    const res = await fetch(`${baseUrl}/requests/${encodeURIComponent(requestId)}/attachments`, {
      method: "POST",
      headers: token ? { Authorization: `Bearer ${token}` } : {},
      body: formData
    });
    const payload = await res.json().catch(() => null);
    if (!res.ok) {
      throw new ApiError(payload?.message || `Upload failed (${res.status})`, res.status, payload?.errorCode);
    }
    return payload;
  }

  async function downloadRequestAttachment(requestId, attachmentId, filename) {
    const baseUrl = window.FlowConfig?.apiBaseUrl;
    const token = window.FlowAuth?.getToken?.();
    const res = await fetch(
      `${baseUrl}/requests/${encodeURIComponent(requestId)}/attachments/${encodeURIComponent(attachmentId)}/download`,
      { headers: token ? { Authorization: `Bearer ${token}` } : {} }
    );
    if (!res.ok) {
      throw new ApiError(`Download failed (${res.status})`, res.status);
    }
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = filename || "attachment";
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  function deleteRequestAttachment(requestId, attachmentId) {
    return request(
      `/requests/${encodeURIComponent(requestId)}/attachments/${encodeURIComponent(attachmentId)}`,
      { method: "DELETE" }
    );
  }

  // Tasks & Inbox (Phase 7)
  function getMyTaskInbox(params = {}) {
    return request(`/tasks/my-inbox${buildQueryString(params)}`, { method: "GET" });
  }

  function listTasks(params = {}) {
    return request(`/tasks${buildQueryString(params)}`, { method: "GET" });
  }

  function getTaskStats() {
    return request("/tasks/stats", { method: "GET" });
  }

  function getTask(id) {
    return request(`/tasks/${encodeURIComponent(id)}`, { method: "GET" });
  }

  function assignTask(id, body) {
    return request(`/tasks/${encodeURIComponent(id)}/assign`, {
      method: "PATCH",
      body: JSON.stringify(body)
    });
  }

  function listTaskDelegationCandidates(id) {
    return request(`/tasks/${encodeURIComponent(id)}/delegation-candidates`, { method: "GET" });
  }

  function updateTaskStatus(id, body) {
    return request(`/tasks/${encodeURIComponent(id)}/status`, {
      method: "PATCH",
      body: JSON.stringify(body)
    });
  }

  function getTaskHistory(id) {
    return request(`/tasks/${encodeURIComponent(id)}/history`, { method: "GET" });
  }

  function addTaskComment(id, body) {
    return request(`/tasks/${encodeURIComponent(id)}/comments`, {
      method: "POST",
      body: JSON.stringify({ body })
    });
  }

  function updateTaskComment(id, commentId, body) {
    return request(`/tasks/${encodeURIComponent(id)}/comments/${encodeURIComponent(commentId)}`, {
      method: "PUT",
      body: JSON.stringify({ body })
    });
  }

  // Approval Engine (Phase 8)
  function approveTask(taskId, body = {}) {
    return request(`/tasks/${encodeURIComponent(taskId)}/approve`, {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function rejectTask(taskId, body) {
    return request(`/tasks/${encodeURIComponent(taskId)}/reject`, {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function sendBackTask(taskId, body) {
    return request(`/tasks/${encodeURIComponent(taskId)}/send-back`, {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function delegateTask(taskId, body) {
    return request(`/tasks/${encodeURIComponent(taskId)}/delegate`, {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function requestTaskInformation(taskId, body) {
    return request(`/tasks/${encodeURIComponent(taskId)}/request-information`, {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function resubmitRequest(requestId, body = {}) {
    return request(`/requests/${encodeURIComponent(requestId)}/resubmit`, {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function getRequestApprovalHistory(requestId) {
    return request(`/requests/${encodeURIComponent(requestId)}/approval-history`, { method: "GET" });
  }

  function getRequestRevisions(requestId) {
    return request(`/requests/${encodeURIComponent(requestId)}/revisions`, { method: "GET" });
  }

  function getTaskApprovalDetails(taskId) {
    return request(`/tasks/${encodeURIComponent(taskId)}/approval-details`, { method: "GET" });
  }

  // SLA & Escalations (Phase 9)
  function getSlaDashboard() {
    return request("/sla/dashboard", { method: "GET" });
  }

  function listActiveSlas(params = {}) {
    return request(`/sla/active${buildQueryString(params)}`, { method: "GET" });
  }

  function listOverdueSlas(params = {}) {
    return request(`/sla/overdue${buildQueryString(params)}`, { method: "GET" });
  }

  function listWarningSlas(params = {}) {
    return request(`/sla/warnings${buildQueryString(params)}`, { method: "GET" });
  }

  function getTaskSla(taskId) {
    return request(`/sla/tasks/${encodeURIComponent(taskId)}`, { method: "GET" });
  }

  function getTaskSlaHistory(taskId) {
    return request(`/sla/tasks/${encodeURIComponent(taskId)}/history`, { method: "GET" });
  }

  function getTaskEscalations(taskId) {
    return request(`/sla/tasks/${encodeURIComponent(taskId)}/escalations`, { method: "GET" });
  }

  function listSlaPolicies(params = {}) {
    return request(`/sla/policies${buildQueryString(params)}`, { method: "GET" });
  }

  function getSlaPolicy(id) {
    return request(`/sla/policies/${encodeURIComponent(id)}`, { method: "GET" });
  }

  function createSlaPolicy(body) {
    return request("/sla/policies", {
      method: "POST",
      body: JSON.stringify(body)
    });
  }

  function updateSlaPolicy(id, body) {
    return request(`/sla/policies/${encodeURIComponent(id)}`, {
      method: "PUT",
      body: JSON.stringify(body)
    });
  }

  function updateSlaPolicyStatus(id, active) {
    return request(`/sla/policies/${encodeURIComponent(id)}/status`, {
      method: "PATCH",
      body: JSON.stringify({ active })
    });
  }

  function deleteSlaPolicy(id) {
    return request(`/sla/policies/${encodeURIComponent(id)}`, { method: "DELETE" });
  }

  function listEscalations(params = {}) {
    return request(`/escalations${buildQueryString(params)}`, { method: "GET" });
  }

  function getEscalationHistory(params = {}) {
    return request(`/escalations/history${buildQueryString(params)}`, { method: "GET" });
  }

  // Phase 10: Notifications, Preferences, Email Delivery, and Audit Logs
  function listNotifications(params = {}) {
    return request(`/notifications${buildQueryString(params)}`, { method: "GET" });
  }

  function getUnreadNotificationCount() {
    return request("/notifications/unread-count", { method: "GET" });
  }

  function getNotification(id) {
    return request(`/notifications/${encodeURIComponent(id)}`, { method: "GET" });
  }

  function markNotificationRead(id) {
    return request(`/notifications/${encodeURIComponent(id)}/read`, { method: "PATCH" });
  }

  function markNotificationUnread(id) {
    return request(`/notifications/${encodeURIComponent(id)}/unread`, { method: "PATCH" });
  }

  function markAllNotificationsRead() {
    return request("/notifications/read-all", { method: "PATCH" });
  }

  function deleteNotification(id) {
    return request(`/notifications/${encodeURIComponent(id)}`, { method: "DELETE" });
  }

  function getNotificationPreferences() {
    return request("/notification-preferences", { method: "GET" });
  }

  function updateNotificationPreferences(payload) {
    return request("/notification-preferences", {
      method: "PUT",
      body: JSON.stringify(payload)
    });
  }

  function getEmailDeliveryStatus() {
    return request("/email-delivery/status", { method: "GET" });
  }

  function getFailedEmailJobs(params = {}) {
    return request(`/email-delivery/failed${buildQueryString(params)}`, { method: "GET" });
  }

  function retryEmailJob(id) {
    return request(`/email-delivery/${encodeURIComponent(id)}/retry`, { method: "POST" });
  }

  function listAuditLogs(params = {}) {
    return request(`/audit-logs${buildQueryString(params)}`, { method: "GET" });
  }

  function getAuditLog(id) {
    return request(`/audit-logs/${encodeURIComponent(id)}`, { method: "GET" });
  }

  function getAuditStatistics() {
    return request("/audit-logs/statistics", { method: "GET" });
  }

  function verifyAuditIntegrity() {
    return request("/audit-logs/verify-integrity", { method: "GET" });
  }

  async function downloadAuditLogsCsv(params = {}) {
    const baseUrl = window.FlowConfig?.apiBaseUrl; if (!baseUrl) { throw new Error("API base URL is not configured"); }
    const token = window.FlowAuth?.getToken ? window.FlowAuth.getToken() : null;
    const headers = {};
    if (token) {
      headers.Authorization = `Bearer ${token}`;
    }
    const response = await fetch(`${baseUrl}/audit-logs/export${buildQueryString(params)}`, {
      method: "GET",
      headers
    });
    if (!response.ok) {
      throw new ApiError("Failed to export audit logs CSV", response.status, "EXPORT_FAILED");
    }
    return response.blob();
  }

  // Phase 11: Analytics & Business Intelligence
  function getAnalyticsOverview(params = {}) {
    return request(`/analytics/overview${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsRequestTrends(params = {}) {
    return request(`/analytics/requests/trends${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsStatusDistribution(params = {}) {
    return request(`/analytics/requests/status-distribution${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsRequestFunnel(params = {}) {
    return request(`/analytics/requests/funnel${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsApprovalOverview(params = {}) {
    return request(`/analytics/approvals/overview${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsApprovalTrends(params = {}) {
    return request(`/analytics/approvals/trends${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsBottlenecks(params = {}) {
    return request(`/analytics/approvals/bottlenecks${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsStagePerformance(params = {}) {
    return request(`/analytics/approvals/stage-performance${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsWorkflowPerformance(params = {}) {
    return request(`/analytics/workflows/performance${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsDepartmentPerformance(params = {}) {
    return request(`/analytics/departments/performance${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsSlaOverview(params = {}) {
    return request(`/analytics/sla/overview${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsSlaTrends(params = {}) {
    return request(`/analytics/sla/compliance-trends${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsEscalations(params = {}) {
    return request(`/analytics/sla/escalations${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsWorkloadDistribution(params = {}) {
    return request(`/analytics/workload/distribution${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsInsights(params = {}) {
    return request(`/analytics/insights${buildQueryString(params)}`, { method: "GET" });
  }

  function getAnalyticsRecommendations(params = {}) {
    return request(`/analytics/recommendations${buildQueryString(params)}`, { method: "GET" });
  }

  async function downloadAnalyticsCsv(reportType, params = {}) {
    const baseUrl = window.FlowConfig?.apiBaseUrl; if (!baseUrl) { throw new Error("API base URL is not configured"); }
    const token = window.FlowAuth?.getToken ? window.FlowAuth.getToken() : null;
    const headers = {};
    if (token) {
      headers.Authorization = `Bearer ${token}`;
    }
    const response = await fetch(`${baseUrl}/analytics/export/${encodeURIComponent(reportType)}${buildQueryString(params)}`, {
      method: "GET",
      headers
    });
    if (!response.ok) {
      throw new ApiError("Failed to export analytics CSV", response.status, "EXPORT_FAILED");
    }
    return response.blob();
  }

  // Phase 12: AI Workflow Copilot
  function getAiStatus() {
    return request("/ai/status", { method: "GET" });
  }

  function aiGenerateWorkflow(prompt) {
    return request("/ai/workflows/generate", {
      method: "POST",
      body: JSON.stringify({ prompt })
    });
  }

  function aiModifyWorkflow(currentDraft, instruction) {
    return request("/ai/workflows/modify", {
      method: "POST",
      body: JSON.stringify({ currentDraft, instruction })
    });
  }

  function aiExplainWorkflow(payload) {
    return request("/ai/workflows/explain", {
      method: "POST",
      body: JSON.stringify(payload)
    });
  }

  function aiValidateWorkflow(draft) {
    return request("/ai/workflows/validate", {
      method: "POST",
      body: JSON.stringify(draft)
    });
  }

  function aiSummarizeRequest(requestId) {
    return request(`/ai/requests/${encodeURIComponent(requestId)}/summarize`, {
      method: "POST"
    });
  }

  function aiAssistTask(requestId, taskId = null) {
    const q = taskId ? `?taskId=${encodeURIComponent(taskId)}` : "";
    return request(`/ai/requests/${encodeURIComponent(requestId)}/assist${q}`, {
      method: "POST"
    });
  }

  function aiAnalyticsInsights(payload) {
    return request("/ai/analytics/insights", {
      method: "POST",
      body: JSON.stringify(payload)
    });
  }

  function aiChat(payload) {
    return request("/ai/chat", {
      method: "POST",
      body: JSON.stringify(payload)
    });
  }

  function listAiConversations(params = {}) {
    return request(`/ai/conversations${buildQueryString(params)}`, { method: "GET" });
  }

  function getAiMessages(conversationId, params = {}) {
    return request(`/ai/conversations/${encodeURIComponent(conversationId)}/messages${buildQueryString(params)}`, {
      method: "GET"
    });
  }

  function deleteAiConversation(conversationId) {
    return request(`/ai/conversations/${encodeURIComponent(conversationId)}`, { method: "DELETE" });
  }

  function getAiUsageLogs(params = {}) {
    return request(`/ai/usage${buildQueryString(params)}`, { method: "GET" });
  }

  function getAiUsageAnalytics() {
    return request("/ai/usage/analytics", { method: "GET" });
  }

  return {
    ApiError,
    request,
    checkHealth,
    register,
    bootstrapAdmin,
    login,
    logout,
    getCurrentUser,
    updateCurrentUser,
    listUsers,
    getUser,
    updateUser,
    updateUserStatus,
    assignUserDepartment,
    updateUserRoles,
    getMyOrganization,
    getMyOrganizationDashboard,
    getOrganization,
    createOrganization,
    updateOrganization,
    listDepartments,
    getDepartment,
    createDepartment,
    updateDepartment,
    updateDepartmentStatus,
    getDepartmentUsers,
    getDepartmentStats,
    createInvitation,
    listInvitations,
    validateInvitation,
    acceptInvitation,
    revokeInvitation,
    getWorkflowDashboard,
    listWorkflows,
    getWorkflow,
    createWorkflow,
    updateWorkflow,
    deleteWorkflow,
    updateWorkflowStatus,
    validateWorkflow,
    publishWorkflow,
    duplicateWorkflow,
    listWorkflowVersions,
    compareWorkflowVersions,
    rollbackWorkflowVersion,
    listWorkflowTemplates,
    getWorkflowTemplate,
    createWorkflowTemplate,
    deleteWorkflowTemplate,
    createWorkflowFromTemplate,
    startWorkflowInstance,
    listWorkflowInstances,
    getWorkflowInstance,
    getWorkflowInstanceHistory,
    getWorkflowInstanceCurrentStep,
    cancelWorkflowInstance,
    listInstancesForWorkflow,
    createRequest,
    listRequests,
    getRequestStats,
    getRequest,
    updateRequestDraft,
    deleteRequestDraft,
    submitRequestDraft,
    cancelRequest,
    addRequestComment,
    updateRequestComment,
    listRequestAttachments,
    uploadRequestAttachment,
    downloadRequestAttachment,
    deleteRequestAttachment,
    getMyTaskInbox,
    listTasks,
    getTaskStats,
    getTask,
    assignTask,
    listTaskDelegationCandidates,
    updateTaskStatus,
    getTaskHistory,
    addTaskComment,
    updateTaskComment,
    approveTask,
    rejectTask,
    sendBackTask,
    delegateTask,
    requestTaskInformation,
    resubmitRequest,
    getRequestApprovalHistory,
    getRequestRevisions,
    getTaskApprovalDetails,
    getSlaDashboard,
    listActiveSlas,
    listOverdueSlas,
    listWarningSlas,
    getTaskSla,
    getTaskSlaHistory,
    getTaskEscalations,
    listSlaPolicies,
    getSlaPolicy,
    createSlaPolicy,
    updateSlaPolicy,
    updateSlaPolicyStatus,
    deleteSlaPolicy,
    listEscalations,
    getEscalationHistory,
    listNotifications,
    getUnreadNotificationCount,
    getNotification,
    markNotificationRead,
    markNotificationUnread,
    markAllNotificationsRead,
    deleteNotification,
    getNotificationPreferences,
    updateNotificationPreferences,
    getEmailDeliveryStatus,
    getFailedEmailJobs,
    retryEmailJob,
    listAuditLogs,
    getAuditLog,
    getAuditStatistics,
    verifyAuditIntegrity,
    downloadAuditLogsCsv,
    getAnalyticsOverview,
    getAnalyticsRequestTrends,
    getAnalyticsStatusDistribution,
    getAnalyticsRequestFunnel,
    getAnalyticsApprovalOverview,
    getAnalyticsApprovalTrends,
    getAnalyticsBottlenecks,
    getAnalyticsStagePerformance,
    getAnalyticsWorkflowPerformance,
    getAnalyticsDepartmentPerformance,
    getAnalyticsSlaOverview,
    getAnalyticsSlaTrends,
    getAnalyticsEscalations,
    getAnalyticsWorkloadDistribution,
    getAnalyticsInsights,
    getAnalyticsRecommendations,
    downloadAnalyticsCsv,
    getAiStatus,
    aiGenerateWorkflow,
    aiModifyWorkflow,
    aiExplainWorkflow,
    aiValidateWorkflow,
    aiSummarizeRequest,
    aiAssistTask,
    aiAnalyticsInsights,
    aiChat,
    listAiConversations,
    getAiMessages,
    deleteAiConversation,
    getAiUsageLogs,
    getAiUsageAnalytics
  };
})();
