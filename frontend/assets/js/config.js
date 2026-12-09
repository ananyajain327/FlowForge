/**
 * FlowForge Frontend Configuration
 * Priority:
 * 1. window.__FLOWFORGE_API_BASE_URL__ (explicit runtime override)
 * 2. <meta name="flowforge-api-base" content="...">
 * 3. http://localhost:8080/api/v1 when opened via local static dev server (:5500 / file:)
 * 4. /api/v1 when served behind Nginx / Docker / production reverse proxy
 */
window.FlowConfig = (() => {
  const metaBase = document
    .querySelector('meta[name="flowforge-api-base"]')
    ?.getAttribute("content")
    ?.trim();

  const isLocalStaticDev =
    window.location.protocol === "file:" ||
    window.location.port === "5500";

  const isLocalHostname =
    window.location.hostname === "localhost" ||
    window.location.hostname === "127.0.0.1" ||
    window.location.hostname === "[::1]";

  // Production static hosting (e.g. Render Static Site): set window.__FLOWFORGE_API_BASE_URL__
  // in frontend/assets/js/runtime-config.js (or a meta tag) to the deployed backend URL.
  // Local non-dev fallback keeps same-origin /api/v1 (Nginx/Docker reverse proxy).
  const defaultBase = isLocalStaticDev
    ? "http://localhost:8080/api/v1"
    : (isLocalHostname ? "/api/v1" : "");

  const apiBaseUrl =
    (window.__FLOWFORGE_API_BASE_URL__ && String(window.__FLOWFORGE_API_BASE_URL__).trim()) ||
    metaBase ||
    defaultBase;

  return {
    apiBaseUrl
  };
})();
