/**
 * FlowForge API Client (Phase 2)
 * Reusable fetch wrapper prepared for future phases. Currently supports live health verification.
 */
window.FlowApi = (() => {
  async function request(path, options = {}) {
    const baseUrl = window.FlowConfig?.apiBaseUrl || "http://localhost:8080/api/v1";
    const url = `${baseUrl}${path}`;

    const headers = {
      Accept: "application/json",
      ...(options.body ? { "Content-Type": "application/json" } : {}),
      ...(options.headers || {})
    };

    const response = await fetch(url, {
      ...options,
      headers
    });

    const contentType = response.headers.get("content-type") || "";
    const payload = contentType.includes("application/json")
      ? await response.json()
      : null;

    if (!response.ok) {
      const errorMessage = payload?.message || `Request failed with status ${response.status}`;
      throw new Error(errorMessage);
    }

    return payload;
  }

  function checkHealth() {
    return request("/health", { method: "GET" });
  }

  return {
    request,
    checkHealth
  };
})();
