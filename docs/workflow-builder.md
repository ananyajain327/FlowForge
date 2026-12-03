# FlowForge — Phase 5: Visual Workflow Builder & Configuration Guide

This document covers the architecture, data model, validation guarantees, versioning model, REST API surface, RBAC rules, and frontend builder introduced in **Phase 5**.

> **Scope note:** Phase 5 focuses strictly on workflow authoring, configuration, form design, validation, versioning, and templates. Runtime request execution, task inbox processing, live approvals, SLA timers, notifications, and AI workflow generation belong to later phases.

---

## 1. Architecture Overview

Phase 5 adds declarative workflow blueprints scoped per organization (`organizations`):

- **Workflow Header (`workflows`)**: Organization-scoped metadata (`name`, `code`, `description`, `category`, `status`, `current_version_number`, `published_version_number`, audit users).
- **Immutable Version Snapshots (`workflow_versions`)**: Every draft edit occurs on a `DRAFT` version (`WorkflowVersionStatus`). Publishing marks that version `PUBLISHED` and archives any prior published version (`ARCHIVED`). Subsequent edits to a published workflow automatically fork a new `DRAFT` version (`version_number + 1`), keeping published versions immutable for future runtime execution (Phase 6).
- **Steps & Transitions (`workflow_steps`, `workflow_transitions`)**: Directed acyclic graph (DAG) supporting `START`, `APPROVAL`, `CONDITION`, and `END` step types, plus structured transition routing (`NEXT`, `CONDITION_TRUE`, `CONDITION_FALSE`, `DEFAULT`).
- **Dynamic Request Form (`workflow_form_definitions`, `workflow_form_fields`)**: Per-version request schema supporting 9 field types (`TEXT`, `TEXTAREA`, `NUMBER`, `EMAIL`, `DATE`, `SELECT`, `RADIO`, `CHECKBOX`, `FILE`) with validation bounds (`minValue`, `maxValue`, `minLength`, `maxLength`, `pattern`, `allowedExtensions`).
- **Prebuilt Templates (`workflow_templates`)**: 6 system-seeded blueprints (`TPL_LEAVE_APPROVAL`, `TPL_PURCHASE_APPROVAL`, `TPL_EXPENSE_REIMBURSEMENT`, `TPL_EMPLOYEE_ONBOARDING`, `TPL_DOCUMENT_APPROVAL`, `TPL_IT_SUPPORT`) instantiated into editable `DRAFT` workflows via `/api/v1/workflows/from-template/{templateId}`.

---

## 2. Database Schema (`V4__phase5_workflows_and_forms.sql`)

| Table | Purpose | Key Constraints / Notes |
|---|---|---|
| `workflows` | Organization workflow container | Unique `(organization_id, code)` |
| `workflow_versions` | Versioned snapshots & SLA JSON config | Unique `(workflow_id, version_number)`, `status` (`DRAFT`, `PUBLISHED`, `ARCHIVED`) |
| `workflow_steps` | Ordered steps per version | Unique `(workflow_version_id, step_key)`, `step_type` (`START`, `APPROVAL`, `CONDITION`, `END`) |
| `workflow_transitions` | Directed edges + structured conditions JSON | References `workflow_version_id`, `from_step_key`, `to_step_key`, `route_type` |
| `workflow_form_definitions` | Form header linked 1:1 to version | Unique `workflow_version_id` |
| `workflow_form_fields` | Ordered form fields + options/validation JSON | Unique `(form_definition_id, field_key)` |
| `workflow_templates` | System workflow template catalog | Unique `code`, seeded by `WorkflowTemplateSeeder` |

Structured JSON columns (`sla_config_json`, `config_json`, `condition_json`, `options_json`, `validation_json`, `template_payload_json`) are stored as `TEXT` via `WorkflowJsonMapper` for cross-compatibility across MySQL 8 and H2 test databases.

---

## 3. Step Configuration & Safe Structured Conditions

### Step Types (`StepType`)
- **`START`**: Entry node (exactly 1 required, no incoming transitions, >= 1 outgoing transition).
- **`APPROVAL`**: Configures `assigneeType` (`ROLE`, `SPECIFIC_USER`, `DEPARTMENT_MANAGER`), `assigneeRole`, `assigneeUserId`, `approvalPolicy` (`ANY_ONE`, `ALL_APPROVERS`), `approvalDeadlineHours`, `required`, and `allowReassignment`.
- **`CONDITION`**: Evaluates structured branch rules (`TransitionRouteType.CONDITION_TRUE` + mandatory `CONDITION_FALSE` / `DEFAULT` fallback).
- **`END`**: Terminal node (>= 1 required, no outgoing transitions).

### Safe Structured Conditions (No Arbitrary Scripts)
FlowForge **never evaluates user-supplied JavaScript, SpEL, or SQL**. Every condition branch stores a structured `ConditionGroupDto`:
- `logic`: `AND` or `OR`
- `rules`: list of `ConditionRuleDto(fieldKey, fieldType, operator, value)`
  - `fieldType`: `TEXT`, `NUMBER`, `BOOLEAN`, `DATE`, `DROPDOWN`
  - `operator`: `EQUALS`, `NOT_EQUALS`, `GREATER_THAN`, `LESS_THAN`, `GREATER_THAN_OR_EQUAL`, `LESS_THAN_OR_EQUAL`, `CONTAINS`, `IS_EMPTY`, `IS_NOT_EMPTY`
- Condition keys must match either a defined form field `fieldKey` or built-in request metadata (`request.department`, `request.priority`, `request.requester_role`). Script-like patterns are actively rejected with `UNSAFE_CONDITION_EXPRESSION`.

---

## 4. Pre-Publish Validation (`WorkflowValidationService`)

Calling `POST /api/v1/workflows/{id}/validate` or `POST /api/v1/workflows/{id}/publish` validates:
1. Workflow metadata and SLA bounds (`reminderBeforeHours < defaultTargetHours`).
2. Dynamic form schema: unique `fieldKey`, valid key format (`^[a-zA-Z][a-zA-Z0-9_]*$`), selectable options for `SELECT`/`RADIO`, `minValue <= maxValue`, `minLength <= maxLength`.
3. Step integrity: exactly 1 `START` step, >= 1 `END` step, valid approval assignees (`ROLE` requires role, `SPECIFIC_USER` requires active user in the same organization).
4. Transition & graph connectivity: valid endpoints, no self-loops, structured condition validation, mandatory `ELSE` fallback branch on every `CONDITION` step, BFS reachability from `START` (detects `ORPHANED_STEP`), reachability to an `END` step, and DFS cycle detection (`CIRCULAR_LOOP_DETECTED`).

If validation fails on publish, `GlobalExceptionHandler` returns HTTP `400` with `errorCode: "WORKFLOW_VALIDATION_FAILED"` and structured `data.errors` / `data.warnings` (`WorkflowValidationResponse`).

---

## 5. REST API Endpoints

### Workflows (`/api/v1/workflows`)
| Method | Path | Access | Description |
|---|---|---|---|
| `POST` | `/api/v1/workflows` | `ADMIN` | Create new draft workflow (v1 `DRAFT`) |
| `GET` | `/api/v1/workflows` | `ADMIN`, `MANAGER`, `APPROVER`, `REQUESTER` | Paginated list with `search`, `category`, `status`; non-Admin/Manager restricted to `PUBLISHED` |
| `GET` | `/api/v1/workflows/dashboard` | `ADMIN`, `MANAGER` | Workflow counts by status, categories, and recently updated workflows |
| `GET` | `/api/v1/workflows/{id}` | All org roles | Fetch full workflow with active version (`PUBLISHED` only for `APPROVER`/`REQUESTER`) |
| `PUT` | `/api/v1/workflows/{id}` | `ADMIN` | Update current `DRAFT` in place, or fork next `DRAFT` version if currently `PUBLISHED` |
| `DELETE` | `/api/v1/workflows/{id}` | `ADMIN` | Hard delete un-published drafts, or archive previously published workflows |
| `PATCH` | `/api/v1/workflows/{id}/status` | `ADMIN` | Transition workflow status (`DRAFT`, `ARCHIVED`) |
| `POST` | `/api/v1/workflows/{id}/validate` | `ADMIN` | Run full graph, form, SLA, and condition validation |
| `POST` | `/api/v1/workflows/{id}/publish` | `ADMIN` | Validate and publish active draft version |
| `POST` | `/api/v1/workflows/{id}/duplicate` | `ADMIN` | Clone active configuration as a fresh v1 `DRAFT` |
| `GET` | `/api/v1/workflows/{id}/versions` | All org roles | Version history (`PUBLISHED` versions only for `APPROVER`/`REQUESTER`) |
| `GET` | `/api/v1/workflows/{id}/versions/compare?fromVersion=&toVersion=` | All org roles | Compare structural diffs (steps, transitions, fields, SLA) between two versions |
| `POST` | `/api/v1/workflows/{id}/versions/{versionNumber}/rollback` | `ADMIN` | Publish a previous version's configuration as a new immutable version |
| `POST` | `/api/v1/workflows/from-template/{templateId}` | `ADMIN` | Instantiate template as an editable `DRAFT` workflow |

### Workflow Templates (`/api/v1/workflow-templates`)
| Method | Path | Access | Description |
|---|---|---|---|
| `GET` | `/api/v1/workflow-templates` | All org roles | List prebuilt workflow templates |
| `GET` | `/api/v1/workflow-templates/{id}` | All org roles | Fetch template details and preview payload |

---

## 6. Frontend Visual Builder UI

Integrated into the FlowForge shell (`frontend/assets/js/shell.js`) and CSS design system (`frontend/assets/css/components.css`):
- **Workflow Catalog (`frontend/pages/workflows.html`, `frontend/assets/js/pages/workflows.js`)**: KPI summary strip, search, category/status filters, publish/duplicate/archive actions, and quick links to the builder and templates.
- **Template Gallery (`frontend/pages/workflow-templates.html`, `frontend/assets/js/pages/workflow-templates.js`)**: Browse prebuilt blueprints, inspect steps & form preview, and create editable drafts in one click.
- **Visual Workflow & Form Builder (`frontend/pages/workflow-builder.html`, `frontend/assets/js/pages/workflow-builder.js`)**:
  - **Flow Studio Tab**: Interactive vertical flow graph (`START` -> `APPROVAL`/`CONDITION` -> `END`) with step reordering (up/down), step property inspector, safe condition rule builder (`AND`/`OR`, field selector, operator, value, `THEN`/`ELSE` branch routing), and real-time validation issue panel.
  - **Form Builder & Preview Tab**: Configure 9 field types, options, required flags, placeholders, min/max validation rules, and live interactive preview via reusable `frontend/assets/js/form-renderer.js` (`window.FlowFormRenderer.renderForm`).
  - **SLA & Metadata Tab**: Configure `defaultTargetHours`, `reminderBeforeHours`, `escalationEnabled`, workflow name/code/category.
  - **Versions Tab**: Inspect version history (`DRAFT`, `PUBLISHED`, `ARCHIVED`).

---

## 7. Future Phase 6 Integration Handoff

Phase 6 (Workflow Execution Engine) can consume published workflows directly from `workflows` + `workflow_versions` (`status = PUBLISHED`):
1. Render submission forms dynamically from `workflow_form_definitions` / `workflow_form_fields` (reusing `FlowFormRenderer`).
2. Pin each submitted `workflow_instance` to its immutable `workflow_version_id` so ongoing requests remain unaffected when admins draft `v(N+1)`.
3. Traverse `workflow_steps` and `workflow_transitions`, evaluating `condition_json` deterministically in Java without dynamic code execution.
