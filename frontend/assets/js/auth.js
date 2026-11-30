/**
 * FlowForge Auth Session Manager (Phase 3)
 * Handles JWT session storage, expiry checks, protected-page guards, and logout.
 *
 * Security note: Storing JWTs in Web Storage (sessionStorage / localStorage) exposes tokens
 * to XSS if malicious scripts ever execute; all dynamic DOM rendering must use FlowUI.escapeHtml
 * or textContent, and tokens are never logged to the console.
 */
window.FlowAuth = (() => {
  const TOKEN_KEY = "ff_access_token";
  const USER_KEY = "ff_auth_user";
  const EXPIRES_KEY = "ff_token_expires_at";

  function getActiveStorage() {
    if (localStorage.getItem(TOKEN_KEY)) return localStorage;
    if (sessionStorage.getItem(TOKEN_KEY)) return sessionStorage;
    return null;
  }

  function saveSession(authData, remember = false) {
    clearSession();
    const targetStorage = remember ? localStorage : sessionStorage;
    targetStorage.setItem(TOKEN_KEY, authData.accessToken);
    targetStorage.setItem(USER_KEY, JSON.stringify(authData.user));
    if (authData.expiresAt) {
      targetStorage.setItem(EXPIRES_KEY, authData.expiresAt);
    }
  }

  function clearSession() {
    [localStorage, sessionStorage].forEach((storage) => {
      storage.removeItem(TOKEN_KEY);
      storage.removeItem(USER_KEY);
      storage.removeItem(EXPIRES_KEY);
    });
  }

  function getToken() {
    const storage = getActiveStorage();
    if (!storage) return null;

    const expiresAt = storage.getItem(EXPIRES_KEY);
    if (expiresAt && Date.parse(expiresAt) <= Date.now()) {
      clearSession();
      return null;
    }
    return storage.getItem(TOKEN_KEY);
  }

  function getUser() {
    const storage = getActiveStorage();
    if (!storage || !getToken()) return null;
    try {
      const raw = storage.getItem(USER_KEY);
      return raw ? JSON.parse(raw) : null;
    } catch {
      clearSession();
      return null;
    }
  }

  function setUser(user) {
    const storage = getActiveStorage();
    if (!storage) return;
    storage.setItem(USER_KEY, JSON.stringify(user));
  }

  function isAuthenticated() {
    return Boolean(getToken());
  }

  function hasRole(roleName) {
    const user = getUser();
    return Boolean(user?.roles?.includes(roleName));
  }

  function hasAnyRole(roleNames) {
    const user = getUser();
    if (!user?.roles?.length) return false;
    return roleNames.some((role) => user.roles.includes(role));
  }

  function requireAuth(loginPath = "login.html") {
    if (!isAuthenticated()) {
      window.location.replace(loginPath);
      return false;
    }
    return true;
  }

  function redirectIfAuthenticated(dashboardPath = "dashboard.html") {
    if (isAuthenticated()) {
      window.location.replace(dashboardPath);
      return true;
    }
    return false;
  }

  async function logout(loginPath = "login.html") {
    try {
      if (getToken() && window.FlowApi?.logout) {
        await window.FlowApi.logout();
      }
    } catch {
      // Clear local session even if backend is offline or token already expired
    } finally {
      clearSession();
      window.location.replace(`${loginPath}?loggedOut=1`);
    }
  }

  return {
    saveSession,
    clearSession,
    getToken,
    getUser,
    setUser,
    isAuthenticated,
    hasRole,
    hasAnyRole,
    requireAuth,
    redirectIfAuthenticated,
    logout
  };
})();
