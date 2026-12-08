# Local Development Setup (Windows)

This guide tracks what is needed on Windows to build and run FlowForge across phases.

---

## 1. Required Tools

| Tool | Purpose | Required From | Notes |
|---|---|---|---|
| **Git** (`2.x`) | Version control & GitHub sync | Phase 0 | Verify with `git --version` |
| **Modern Browser** | Preview HTML/CSS/JS frontend | Phase 1 | Chrome, Edge, or Firefox |
| **Java JDK 21** | Compile & run Spring Boot backend | Phase 2 | Set `JAVA_HOME` to JDK 21 folder |
| **MySQL Server 8.x** | Relational database | Phase 2 | Create local `flowforge` database & user |
| **Maven Wrapper (`mvnw.cmd`)** | Build backend without global Maven | Phase 2 | Included inside `backend/` in Phase 2 |
| **IDE** (IntelliJ IDEA Community or VS Code) | Java & web development | Phase 1–2 | Install Java Extension Pack if using VS Code |
| **Postman** (or Swagger UI) | Test REST APIs | Phase 2+ | Swagger UI is built into backend |
| **Docker Desktop** | Containerized deployment | Phase 15 | Optional until deployment phase |

---

## 2. One-Time Git Configuration Check

Verify your Git identity before making commits:

```powershell
git config --global user.name "Your Name"
git config --global user.email "your-email@example.com"
```

---

## 3. Persistent Local H2 Profile (Recommended for Normal Local Use)

Use the `local` profile for normal local application execution. It uses a
file-based H2 database that survives backend restarts. Do **not** run the
`test` profile for application data: `test` uses in-memory H2 and is reset on
every backend restart.

From the repository root:

```powershell
.\scripts\start-local.ps1
```

The script:

- activates the `local` Spring profile and binds the backend to `127.0.0.1`
- creates `%LOCALAPPDATA%\FlowForge\data\flowforge_local.mv.db`
- creates stable local JWT/bootstrap secrets under `%LOCALAPPDATA%\FlowForge\secrets` (bootstrap endpoint remains disabled by default; secret is for explicit controlled bootstrap only)
- keeps Flyway enabled and Hibernate in `validate` mode
- leaves the H2 console disabled

If you prefer to start Maven manually, set the required environment variables
first, then run:

```powershell
$env:FLOWFORGE_LOCAL_DATA_DIR = "$env:LOCALAPPDATA\FlowForge\data"
$env:JWT_SECRET = "<at-least-32-character-local-secret>"
$env:BOOTSTRAP_ENABLED = "false"  # keep disabled for normal multi-tenant local use
$env:BOOTSTRAP_SECRET = "<local-bootstrap-secret>"  # required only if BOOTSTRAP_ENABLED=true
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

The local profile does not connect to MySQL. Automated tests remain isolated in
the `test` profile and continue using in-memory H2.

---

## 4. Environment Variables (`.env`)

Before running the Spring Boot backend (Phase 2+):

1. Copy `.env.example` to `.env` in the repository root.
2. Fill in your local MySQL credentials (`DB_USERNAME`, `DB_PASSWORD`) and a random `JWT_SECRET`.
3. Never commit `.env` to Git (`.gitignore` already excludes it).

---

## 5. MySQL Database Initialization (Phase 2)

Once ready for Phase 2, create the empty schema in MySQL 8 (Flyway will create all tables automatically):

```sql
CREATE DATABASE flowforge CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

---

## 6. Note on OneDrive Folders

If your project resides inside `OneDrive\Desktop`, OneDrive background sync can occasionally lock Maven `target/` or `.git` files during builds. `.gitignore` excludes `target/` from Git, and pausing OneDrive sync temporarily during heavy Maven builds helps avoid Windows file-locking errors.
