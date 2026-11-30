/**
 * FlowForge Centralized API Client (Phase 3)
 * Automatically attaches JWT Bearer tokens and normalizes backend ApiResponse errors.
 */
window.FlowApi = (() => {
  class ApiError extends Error {
    constructor(message, status, errorCode = null, fieldErrors = null) {
      super(message);
      this.name = "ApiError";
      this.status = status;
      this.errorCode = errorCode;
      this.fieldErrors = fieldErrors;
    }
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
          window.location.pathname.endsWith("/register.html");
        if (!isAuthPage) {
          window.location.replace("login.html?expired=1");
        }
      }
      const errorMessage = payload?.message || `Request failed with status ${response.status}`;
      throw new ApiError(errorMessage, response.status, payload?.errorCode, payload?.fieldErrors);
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

  function getCurrentUser() {
    return request("/users/me", { method: "GET" });
  }

  function updateCurrentUser(body) {
    return request("/users/me", {
      method: "PUT",
      body: JSON.stringify(body)
    });
  }

  return {
    ApiError,
    request,
    checkHealth,
    register,
    login,
    logout,
    getCurrentUser,
    updateCurrentUser
  };
})();
