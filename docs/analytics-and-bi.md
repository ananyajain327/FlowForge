# FlowForge — Phase 11: Advanced Analytics & Business Intelligence

## 1. Architecture & Aggregation Strategy
- **Module**: `com.flowforge.analytics` (`controller`, `service`, `repository`, `dto`)
- **Query Strategy**: `AnalyticsQueryRepository` uses parameterized JPA Criteria API `GROUP BY` and projection queries (`Tuple`) rather than loading full entity graphs into Java memory.
- **Database Indexes (`V11__phase11_analytics_indexes.sql`)**: Composite indexes added on `requests`, `approvals`, `tasks`, `sla_tracking_records`, and `sla_escalations`.
- **Timezone Strategy**: All date buckets (`DAY`, `WEEK`, `MONTH`) and period comparisons use **UTC** (`ZoneOffset.UTC`) consistently across backend and frontend.

## 2. Metric Definitions
- **Average Approval Time**: Mean elapsed hours between `task.assignedAt` and `approval.decidedAt`.
- **Median Approval Time**: Median of elapsed approval hours across decisions in the selected window.
- **Average Request Completion Time**: Mean elapsed hours between `request.submittedAt` and `request.completedAt`.
- **SLA Compliance Rate**: `(completedWithinSla / completedSlaRecords) * 100` (defaults to `100.0%` when no records are completed and `0` are breached, or `0.0%` when breached with `0` completed; zero denominators never produce `NaN`).
- **Approval / Rejection Rate**: `(decisionCount / totalProcessedDecisions) * 100`.
- **Workflow Completion Rate**: `(completedExecutions / totalExecutions) * 100`.
- **Period-over-Period Change**: `((current - previous) / previous) * 100` where `previous` is an equal-length window immediately preceding `startDate`; returns `null` (`N/A` in UI) when `previous == 0` and `current > 0`.

## 3. Role-Based Visibility (Enforced on Backend)
- **ADMIN**: Organization-wide analytics across all departments, workflows, and team members.
- **MANAGER**: Restricted to authorized departments (managed departments + own department). Requesting another department returns `403 Forbidden`.
- **APPROVER**: Scoped to their own approval decisions/tasks; blocked (`403 Forbidden`) from org-wide department comparisons and team workload views.
- **REQUESTER**: Scoped strictly to their own submitted requests; blocked (`403 Forbidden`) from department comparisons and team workload views.

## 4. Actionable Insights (Rule-Based)
`AnalyticsInsightService` derives deterministic insights from live metrics (e.g., SLA breaches, SLA compliance drops >5%, completion speedups ≥10%, top approval bottlenecks meeting minimum sample thresholds, high-rejection workflows, unassigned tasks, and department workload concentration). AI-generated insights are intentionally deferred to Phase 12.

## 5. REST APIs
- `GET /api/v1/analytics/overview`
- `GET /api/v1/analytics/requests/trends`, `/status-distribution`, `/funnel`, `/processing-time`
- `GET /api/v1/analytics/approvals/overview`, `/trends`, `/bottlenecks`, `/stage-performance`
- `GET /api/v1/analytics/workflows/performance`, `/comparison`
- `GET /api/v1/analytics/departments/performance`, `/comparison`
- `GET /api/v1/analytics/sla/overview`, `/compliance-trends`, `/escalations`
- `GET /api/v1/analytics/workload/distribution`, `/users`, `/unassigned`
- `GET /api/v1/analytics/insights`
- `GET /api/v1/analytics/export/{reportType}` (`requests`, `workflows`, `departments`, `sla`, `bottlenecks`, `workload`) — streaming CSV with timestamp, filter header, and formula-injection protection.
