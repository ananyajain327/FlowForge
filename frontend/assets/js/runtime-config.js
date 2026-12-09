// Production API base URL for deployed static hosting (Render).
// Local static dev (:5500/file:) keeps localhost default from config.js.
(function () {
  var isLocalStaticDev = window.location.protocol === "file:" || window.location.port === "5500";
  if (!isLocalStaticDev) {
    window.__FLOWFORGE_API_BASE_URL__ = window.__FLOWFORGE_API_BASE_URL__ || "https://flowforge-backend-u0yr.onrender.com/api/v1";
  }
})();