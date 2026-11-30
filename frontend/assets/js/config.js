/**
 * FlowForge Frontend Configuration
 * Supports optional <meta name="flowforge-api-base" content="..."> or window.__FLOWFORGE_API_BASE_URL__ override.
 */
window.FlowConfig = (() => {
  const metaBase = document
    .querySelector('meta[name="flowforge-api-base"]')
    ?.getAttribute("content")
    ?.trim();

  const apiBaseUrl =
    (window.__FLOWFORGE_API_BASE_URL__ && String(window.__FLOWFORGE_API_BASE_URL__).trim()) ||
    metaBase ||
    "http://localhost:8080/api/v1";

  return {
    apiBaseUrl
  };
})();
