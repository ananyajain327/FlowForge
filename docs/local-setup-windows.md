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

## 3. Environment Variables (`.env`)

Before running the Spring Boot backend (Phase 2+):

1. Copy `.env.example` to `.env` in the repository root.
2. Fill in your local MySQL credentials (`DB_USERNAME`, `DB_PASSWORD`) and a random `JWT_SECRET`.
3. Never commit `.env` to Git (`.gitignore` already excludes it).

---

## 4. MySQL Database Initialization (Phase 2)

Once ready for Phase 2, create the empty schema in MySQL 8 (Flyway will create all tables automatically):

```sql
CREATE DATABASE flowforge CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

---

## 5. Note on OneDrive Folders

If your project resides inside `OneDrive\Desktop`, OneDrive background sync can occasionally lock Maven `target/` or `.git` files during builds. `.gitignore` excludes `target/` from Git, and pausing OneDrive sync temporarily during heavy Maven builds helps avoid Windows file-locking errors.
