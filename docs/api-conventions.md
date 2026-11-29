# FlowForge REST API Conventions

## 1. Base Path & Versioning

All endpoints live under:

```text
/api/v1/<resource>
```

Interactive OpenAPI/Swagger documentation will be available at `/swagger-ui.html` starting in Phase 2.

---

## 2. Standard JSON Response Envelope

Every successful response uses `ApiResponse<T>`:

```json
{
  "success": true,
  "message": "Operation completed successfully",
  "data": {},
  "timestamp": "2026-11-29T17:30:00Z"
}
```

Every error response uses a consistent error payload handled centrally by `GlobalExceptionHandler`:

```json
{
  "success": false,
  "message": "Validation failed",
  "errorCode": "VALIDATION_ERROR",
  "fieldErrors": {
    "email": "must be a well-formed email address"
  },
  "timestamp": "2026-11-29T17:30:00Z"
}
```

---

## 3. HTTP Status Codes

| Code | Usage |
|---|---|
| `200 OK` | Successful GET, PUT/PATCH, or action endpoint |
| `201 Created` | Resource created (`POST`) |
| `204 No Content` | Deletion with empty body (when applicable) |
| `400 Bad Request` | Bean validation errors or invalid workflow state transition |
| `401 Unauthorized` | Missing, expired, or invalid JWT |
| `403 Forbidden` | Authenticated user lacks required role or belongs to another organization |
| `404 Not Found` | Resource does not exist within user's organization |
| `409 Conflict` | Duplicate email/code or optimistic lock conflict on simultaneous approval |
| `429 Too Many Requests` | Rate limit triggered (auth or AI endpoints) |

---

## 4. Authentication Header

Protected endpoints require a JWT Bearer token:

```http
Authorization: Bearer <jwt_access_token>
```

---

## 5. Planned Endpoint Groups

- **Auth**: `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `GET /api/v1/auth/me`
- **Organization & Users**: `/api/v1/organizations`, `/api/v1/departments`, `/api/v1/users`
- **Workflows**: `/api/v1/workflows`, `/api/v1/workflows/{id}/versions`, `/publish`, `/duplicate`, `/archive`
- **Requests**: `/api/v1/requests`, `/api/v1/requests/{id}/cancel`, `/api/v1/requests/{id}/resubmit`
- **Tasks & Approvals**: `/api/v1/tasks`, `/api/v1/tasks/{id}/reassign`, `/approve`, `/reject`, `/request-changes`
- **SLA**: `/api/v1/sla-policies`, `/api/v1/sla-events`
- **Notifications**: `/api/v1/notifications`, `/api/v1/notifications/unread-count`, `/read`
- **Audit & Analytics**: `/api/v1/audit-logs`, `/api/v1/analytics/overview`, `/sla`, `/workload`
- **AI Copilot**: `POST /api/v1/ai/workflows/generate`
