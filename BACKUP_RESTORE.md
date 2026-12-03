# FlowForge — MySQL Backup & Restore Guide

FlowForge stores all persistent operational data (organizations, users, workflows, requests, approvals, SLAs, notifications, hash-chained audit logs, and AI conversations) in **MySQL 8**.

> **Rule**: Never run `flyway clean`, `DROP DATABASE`, or `docker compose down -v` in production.

---

## 1. Creating a Backup (Docker Compose)

Run `mysqldump` against the running `mysql` container and compress the output with `gzip`:

```bash
mkdir -p backups
docker compose exec -T mysql mysqldump \
  --single-transaction \
  --routines \
  --triggers \
  --set-gtid-purged=OFF \
  -u root -p"$DB_ROOT_PASSWORD" "$DB_NAME" | gzip > "backups/flowforge_$(date +%Y%m%d_%H%M%S).sql.gz"
```

### Standalone MySQL Server (Without Docker)

```bash
mysqldump --single-transaction --routines --triggers -h "$DB_HOST" -P "$DB_PORT" -u "$DB_USERNAME" -p "$DB_NAME" | gzip > "backups/flowforge_$(date +%Y%m%d_%H%M%S).sql.gz"
```

---

## 2. Automated Daily Backup (Linux Cron Example)

Add to crontab (`crontab -e`) for a daily 02:00 AM backup and 14-day retention:

```cron
0 2 * * * cd /opt/flowforge && /usr/bin/docker compose exec -T mysql mysqldump --single-transaction -u root -p"$DB_ROOT_PASSWORD" flowforge_db | gzip > /opt/flowforge/backups/flowforge_$(date +\%F).sql.gz && find /opt/flowforge/backups -name "*.sql.gz" -mtime +14 -delete
```

---

## 3. Restoring from a Backup

### Step 1: Stop the Backend (Prevent Writes During Restore)

```bash
docker compose stop backend
```

### Step 2: Restore the SQL Dump

```bash
gunzip -c backups/flowforge_YYYYMMDD_HHMMSS.sql.gz | docker compose exec -T mysql mysql -u root -p"$DB_ROOT_PASSWORD" "$DB_NAME"
```

### Step 3: Restart the Backend & Verify Integrity

```bash
docker compose start backend
docker compose logs -f backend
```

After startup, verify:
1. `GET /api/v1/health` returns `UP`.
2. An `ADMIN` can call `GET /api/v1/audit-logs/verify-integrity` to confirm the SHA-256 audit log chain is intact.
