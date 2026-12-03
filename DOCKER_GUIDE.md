# FlowForge — Docker & Compose Guide

This guide explains how to run the complete **FlowForge** stack (**MySQL 8 + Spring Boot Backend + Nginx Frontend**) using Docker and Docker Compose.

---

## 1. Prerequisites

- **Docker Engine** 24+ (or **Docker Desktop** on Windows/macOS)
- **Docker Compose v2** (`docker compose version`)

---

## 2. How the Containers Work Together

1. **`mysql` (`mysql:8.4`)**: Stores all FlowForge data in a persistent named Docker volume (`flowforge_mysql_data`). Runs a health check (`mysqladmin ping`) before the backend starts.
2. **`backend` ([`backend/Dockerfile`](backend/Dockerfile))**:
   - Multi-stage build: compiles the Spring Boot fat JAR with Java 21 + Maven, then copies only the JAR into a minimal non-root JRE Alpine image.
   - Runs Flyway migrations (`V1`–`V12`) automatically on startup in `prod` profile (`ddl-auto=validate`).
   - Exposes `/api/v1/health` for container health checks.
3. **`frontend` ([`frontend/Dockerfile`](frontend/Dockerfile) + [`frontend/nginx.conf`](frontend/nginx.conf))**:
   - Serves the static HTML/CSS/JS UI via Nginx and reverse-proxies `/api/` requests to `http://backend:8080/api/`.
   - Because `frontend/assets/js/config.js` defaults to `/api/v1` when served through Nginx, no hardcoded backend URLs or extra CORS steps are required for single-origin Docker deployments.

---

## 3. Quick Start (Beginner-Friendly)

### Step 1: Create your `.env` file

Copy `.env.example` to `.env` in the repository root:

```bash
cp .env.example .env
```

Open `.env` and set strong values for at least:
- `SPRING_PROFILES_ACTIVE=prod`
- `DB_PASSWORD`
- `DB_ROOT_PASSWORD`
- `JWT_SECRET` (at least 32 random characters)
- `OPENAPI_ENABLED=false` (recommended in production)
- `AI_MOCK_ENABLED=false` (set `AI_PROVIDER=gemini` or `openai` and provide `AI_API_KEY` if enabling live AI)

> **Never commit `.env` to GitHub.** It is already listed in `.gitignore` and `.dockerignore`.

### Step 2: Build and Start All Services

```bash
docker compose up -d --build
```

### Step 3: Check Container Health

```bash
docker compose ps
docker compose logs -f backend
```

Once healthy:
- **Web App**: `http://localhost` (or `http://localhost:<FRONTEND_PORT>`)
- **Backend Health**: `http://localhost:8080/api/v1/health`

---

## 4. Common Commands

| Action | Command |
|---|---|
| Stop containers (keep database data) | `docker compose down` |
| Restart backend after config change | `docker compose up -d --no-deps --build backend` |
| View MySQL logs | `docker compose logs -f mysql` |
| Open MySQL shell | `docker compose exec mysql mysql -u root -p` |
| Remove containers **and delete database volume** (DESTRUCTIVE) | `docker compose down -v` |
