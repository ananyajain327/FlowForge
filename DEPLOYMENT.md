# FlowForge — Production Deployment Guide

## 1. Hosting Options Evaluation

| Option | Compatibility with FlowForge | Cost & Complexity | Notes |
|---|---|---|---|
| **VPS with Docker Compose + Caddy/Nginx (Recommended)** | Native support for `mysql:8.4` + Java 21 backend + Nginx frontend in one `docker-compose.yml` | Predictable flat monthly VPS cost; simple single-server management | Automatic TLS/HTTPS via Caddy or Certbot + Nginx; persistent local volume for MySQL |
| **Railway** | Good support for Dockerfiles + managed MySQL | Usage-based pricing; paid tiers for persistent production workloads | Deploy `backend/Dockerfile`, `frontend/Dockerfile`, and managed MySQL; set `API_BASE_URL` / CORS |
| **Render** | Supports Docker web services + static sites | Managed MySQL/Postgres pricing varies; free services may spin down | Requires external managed MySQL 8 (Render natively offers PostgreSQL) |
| **Fly.io** | Supports Docker containers + volumes globally | Usage-based pricing | Requires running MySQL on a Fly Volume or external managed MySQL |

> **Recommendation**: For FlowForge's existing **MySQL 8 + Spring Boot + Nginx** stack, deploying `docker-compose.yml` on a **Linux VPS behind Caddy (or Nginx + Let's Encrypt)** is the simplest, most reliable, and most cost-predictable setup.

---

## 2. Production Security Checklist

Before exposing FlowForge to the internet:

1. **Profile**: Set `SPRING_PROFILES_ACTIVE=prod` (activates `application-prod.properties`).
2. **JWT Secret**: Generate a unique 32+ character random `JWT_SECRET` (e.g., `openssl rand -base64 48`).
3. **Database**:
   - Use strong, unique `DB_PASSWORD` and `DB_ROOT_PASSWORD`.
   - Do **not** expose MySQL port `3306` publicly on the host firewall.
   - `spring.jpa.hibernate.ddl-auto=validate` and `spring.flyway.clean-disabled=true` are enforced in `prod`.
4. **Disable Dev Endpoints**:
   - Keep `OPENAPI_ENABLED=false` in production so `/swagger-ui.html` and `/v3/api-docs` are disabled.
   - Keep `AI_MOCK_ENABLED=false` in production unless intentionally demonstrating without an API key.
5. **CORS & Frontend Origin**:
   - Set `CORS_ALLOWED_ORIGINS=https://your-domain.example` and `FRONTEND_BASE_URL=https://your-domain.example`.
   - Never use `*` in `CORS_ALLOWED_ORIGINS`.
6. **HTTPS**:
   - Terminate TLS at your reverse proxy (Caddy / Nginx + Let's Encrypt) or hosting platform load balancer.
   - `server.forward-headers-strategy=framework` is enabled in `application-prod.properties` so forwarded `X-Forwarded-*` headers work cleanly.

---

## 3. VPS Deployment Steps (Docker + Caddy HTTPS)

### Step 1: Provision Server & Install Docker
On an Ubuntu 24.04 VPS (with ports `80` and `443` open, and `3306` / `8080` closed to the public):

```bash
git clone https://github.com/ananyajain327/FlowForge.git /opt/flowforge
cd /opt/flowforge
cp .env.example .env
nano .env
```

### Step 2: Configure `.env` for Production
Set:
- `SPRING_PROFILES_ACTIVE=prod`
- `FRONTEND_PORT=127.0.0.1:3000` (or bind `8081` locally and let Caddy handle `80`/`443`)
- `CORS_ALLOWED_ORIGINS=https://app.yourdomain.com`
- `FRONTEND_BASE_URL=https://app.yourdomain.com`
- `OPENAPI_ENABLED=false`
- `JWT_SECRET=<your-64-char-random-secret>`
- `DB_PASSWORD=<strong-password>` and `DB_ROOT_PASSWORD=<strong-root-password>`

### Step 3: Start FlowForge Containers

```bash
docker compose up -d --build
docker compose ps
```

### Step 4: Configure Reverse Proxy with Automatic HTTPS (Caddy Example)

In `/etc/caddy/Caddyfile`:

```caddy
app.yourdomain.com {
    reverse_proxy 127.0.0.1:3000
}
```

Reload Caddy (`sudo systemctl reload caddy`). Caddy automatically provisions and renews Let's Encrypt TLS certificates, and `frontend` Nginx proxies `/api/` to `backend:8080`.

---

## 4. Post-Deployment Verification

1. Open `https://app.yourdomain.com` and verify the landing page loads over HTTPS.
2. Verify `https://app.yourdomain.com/api/v1/health` returns `{"status":"UP"}` (and `/swagger-ui.html` is blocked when `OPENAPI_ENABLED=false`).
3. **Bootstrap the first ADMIN** (if you did not set `BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` in `.env`):
   ```bash
   curl -X POST https://app.yourdomain.com/api/v1/auth/bootstrap-admin \
     -H "Content-Type: application/json" \
     -H "X-Bootstrap-Secret: $BOOTSTRAP_SECRET" \
     -d '{"fullName":"Admin User","email":"admin@yourdomain.com","password":"StrongPassword1!","confirmPassword":"StrongPassword1!","organizationName":"Your Org"}'
   ```
   *(This endpoint works only when zero `ADMIN` users exist in the database.)*
4. Log in as that `ADMIN`, create a department, invite a requester/approver, publish a workflow, submit a request, approve a task, and verify Analytics & Audit Logs.
5. Run `docker compose restart backend` and verify all records persist in MySQL.
