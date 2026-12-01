# FlowForge — Phase 12: AI Workflow Copilot & Intelligent Automation

## Overview

Phase 12 adds a provider-agnostic **AI Workflow Copilot** (`com.flowforge.ai`) to FlowForge with strict **human-in-the-loop**, **prompt-injection**, **schema-validation**, and **tenant-isolation** guardrails.

### Key Capabilities

1. **AI Workflow Generator (`POST /api/v1/ai/workflows/generate`)**
   - Converts natural language descriptions into structured `WorkflowRequest` drafts (steps, transitions, conditional rules, dynamic form fields, SLA configuration, escalation & notification suggestions).
   - Validated against FlowForge's `WorkflowValidationService` before returning.
   - **Never auto-publishes**: admins/managers review, edit, save draft, and publish manually in the Workflow Builder.

2. **AI Workflow Modification & Explanation (`POST /api/v1/ai/workflows/modify`, `/explain`, `/validate`)**
   - Suggests structured modifications to an existing workflow draft with a change summary.
   - Generates plain-language explanations of workflow steps, approver roles, conditional branches, and SLA targets.

3. **Request Summarization & Approval Assist (`POST /api/v1/ai/requests/{requestId}/summarize`, `/assist`)**
   - Summarizes request form data, timeline events, comments, and SLA status.
   - Provides an advisory review checklist for approvers without ever auto-approving, auto-rejecting, or mutating tasks.

4. **AI Analytics Insights (`POST /api/v1/ai/analytics/insights`)**
   - Grounded in live MySQL aggregation queries from `AnalyticsService` (KPIs, stage bottlenecks, SLA compliance, workload distribution).
   - Restricted to `ADMIN` and `MANAGER` roles.

5. **Multi-Turn AI Copilot Chat & Usage Tracking**
   - Persistent per-user, per-organization conversations (`ai_conversations`, `ai_messages`).
   - Per-call token, latency, provider, and error tracking (`ai_usage_logs`) with an `ADMIN`-only analytics endpoint (`/api/v1/ai/usage/analytics`).

---

## Configuration & Providers

Configure via environment variables (never commit API keys):

```properties
AI_ENABLED=true
AI_PROVIDER=mock          # gemini | openai | mock
AI_API_KEY=               # Required when AI_PROVIDER is gemini or openai
AI_MODEL=gemini-2.0-flash
AI_BASE_URL=
AI_TIMEOUT_SECONDS=25
AI_MAX_RETRIES=1
AI_RATE_LIMIT_PER_MINUTE=30
AI_MOCK_ENABLED=true
```

- **Mock Development Mode (`AI_PROVIDER=mock`)**: Returns deterministic, clearly labeled (`mockMode: true`) structured responses for local development and automated testing without requiring external API keys.
- **Disabled Mode (`AI_ENABLED=false`)**: Returns HTTP `503 Service Unavailable` cleanly while keeping all core FlowForge features operational.

---

## Security & Guardrails

- **Prompt Injection Defense (`AiSecurityGuard`)**: Blocks common prompt-injection phrases and redacts secrets/bearer tokens before sending context to an LLM.
- **Output Validation (`AiWorkflowValidationService`)**: Rejects malformed JSON, `<script>`/SQL-like payloads, and unsupported step/field types, and runs `WorkflowValidationService`.
- **Rate Limiting (`AiRateLimiter`)**: Sliding-window per-`(organizationId, userId)` limit returning HTTP `429`.
- **Tenant & Role Isolation**: All endpoints enforce JWT authentication, organization scoping, and `@PreAuthorize` role checks.
