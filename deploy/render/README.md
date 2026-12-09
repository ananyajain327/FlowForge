# Render deployment (FlowForge)

This repo is prepared for a **Render Blueprint-style** setup, but final service creation/secrets must be done in the Render Dashboard (no secrets committed).

## Architecture (no DB migration)
- `flowforge-mysql`: Render **private Docker service** using `mysql:8.4` image with persistent disk (`/var/lib/mysql`). **Do not expose publicly**.
- `flowforge-backend`: Render Docker web service (Java 21 / Spring Boot, `prod` profile), connects to MySQL over Render private network.
- `flowforge-frontend`: Render static site serving `frontend/` (no localhost API URL in production).

## What I must get from Render (do not guess)
- MySQL private service **internal hostname/address** and port (from Render service dashboard/private networking info) -> set as `DB_HOST`.
- Backend public URL (`https://...onrender.com`) -> use for health checks and frontend runtime config.
- Frontend public URL (`https://...onrender.com`) -> set as `CORS_ALLOWED_ORIGINS` and `FRONTEND_BASE_URL`.

## Required Render env vars (names only; set values in dashboard)
### MySQL private service
- `MYSQL_DATABASE=flowforge_db`
- `MYSQL_USER=flowforge_user`
- `MYSQL_PASSWORD` (secret)
- `MYSQL_ROOT_PASSWORD` (secret)

### Backend web service
- `SPRING_PROFILES_ACTIVE=prod`
- `PORT` (Render injects automatically; app reads `PORT`/`SERVER_PORT`)
- `DB_HOST` (Render internal MySQL hostname/address)
- `DB_PORT=3306`
- `DB_NAME=flowforge_db`
- `DB_USERNAME=flowforge_user`
- `DB_PASSWORD` (secret)
- `DB_USE_SSL=false` (private network default; enable only if MySQL TLS configured)
- `JWT_SECRET` (secret, >=32 chars)
- `OPENAPI_ENABLED=false`
- `AI_MOCK_ENABLED=false`
- `CORS_ALLOWED_ORIGINS` (exact frontend origin)
- `FRONTEND_BASE_URL` (exact frontend origin)
- `MAIL_ENABLED=false` (unless SMTP configured)

### Frontend static site
- No secret env vars required.
- Set `frontend/assets/js/runtime-config.js` `window.__FLOWFORGE_API_BASE_URL__` to `https://<backend>.onrender.com/api/v1` before deploying frontend (or use Render build-time replacement workflow you control). Do not commit real secrets.

## Safe DB init / migration / backup
- Flyway is enabled; schema is managed by existing `V1-V19` migrations. Do **not** run Flyway clean/repair/baseline.
- On first backend start with empty MySQL volume, Flyway applies migrations automatically.
- To migrate existing data: take backup from source MySQL, restore into Render MySQL using Render-provided private connectivity method (shell/approved admin tool), then start backend and verify `flyway_schema_history` = 19 success / 0 failed.
- Backups: use `mysqldump` from a trusted admin environment connected to Render private endpoint; store dumps securely outside Git.