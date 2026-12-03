# FlowForge — Resume, GitHub & LinkedIn Portfolio Kit

## 1. Resume Project Description (Concise)
**FlowForge — Configurable Workflow Automation & SLA Management Platform** *(Java 21, Spring Boot 3, MySQL 8, Flyway, Spring Security/JWT, Docker, HTML5/Bootstrap 5/JS)*
A multi-tenant full-stack workflow automation platform enabling organizations to visually design approval workflows, execute dynamic forms with conditional routing, enforce SLAs and escalations, track hash-chained audit logs, analyze operational bottlenecks, and generate validated workflow drafts via a pluggable AI Copilot.

## 2. Three Strong Resume Bullet Points
- Architected a **multi-tenant workflow & approval engine** in **Java 21 / Spring Boot 3 / MySQL 8** supporting versioned workflow snapshots, structured conditional branching, `ANY_ONE`/`ALL_APPROVERS`/`SEQUENTIAL`/`PARALLEL` approval policies, and **Flyway** (`V1`–`V12`) schema migrations.
- Engineered **automated SLA monitoring, event-driven notifications, and SHA-256 hash-chained audit logs**, paired with a **Spring Security / JWT** RBAC layer (brute-force rate limiting, JTI token revocation, tenant isolation, CSV formula-injection protection) verified by **63 automated integration tests**.
- Built an interactive **Analytics & BI dashboard** (repository-level SQL/JPQL aggregations across 12 KPIs and funnel metrics) and a **provider-agnostic AI Workflow Copilot** (Gemini/OpenAI/Mock) with prompt-injection guards, schema validation, and Docker Compose CI packaging.

## 3. GitHub Repository Description & Topics
- **Description**:
  `Multi-tenant workflow automation, approval engine, SLA escalation, hash-chained audit trail, BI analytics, and AI Copilot platform built with Java 21, Spring Boot 3, MySQL 8, Flyway, and Docker.`
- **Recommended GitHub Topics**:
  `java`, `spring-boot`, `mysql`, `flyway`, `workflow-engine`, `jwt-authentication`, `rbac`, `sla-management`, `docker`, `full-stack`, `ai-copilot`

## 4. LinkedIn Project Description
I built **FlowForge**, a full-stack workflow automation and SLA management platform designed for colleges, offices, and growing teams that still rely on scattered emails and spreadsheets for approvals.

Key capabilities include:
- Visual workflow builder with conditional routing, dynamic form fields, and immutable published versions
- Multi-policy approval engine (`ANY_ONE`, `ALL_APPROVERS`, `SEQUENTIAL`, `PARALLEL`), delegation, and send-back revisions
- Automated SLA tracking, pause/resume on revisions, and multi-level escalations
- Event-driven in-app & SMTP email notifications + per-organization SHA-256 hash-chained audit logs
- Executive Analytics & BI dashboard + provider-agnostic AI Workflow Copilot with strict human-in-the-loop guardrails
- Production-ready Docker Compose stack (`MySQL 8.4` + `Spring Boot` + `Nginx`) and GitHub Actions CI

## 5. Short Placement Interview Introduction (30 Seconds)
"FlowForge is a full-stack workflow automation and SLA management platform I built with Java 21, Spring Boot, MySQL, and JavaScript. It lets organizations create custom approval workflows without code, route requests through conditional branches and multi-approver policies, monitor SLAs with automated escalations, and inspect analytics and hash-chained audit logs—all secured with JWT, RBAC, and tenant isolation."
