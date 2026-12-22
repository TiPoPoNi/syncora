# Syncora — REST API & OpenAPI Reference

Syncora exposes an interactive **OpenAPI 3 / Swagger UI** specification powered by Springdoc OpenAPI:

- **Swagger UI**: `GET /swagger-ui.html` (redirects to `/swagger-ui/index.html`)
- **OpenAPI 3 JSON Spec**: `GET /v3/api-docs`
- **Authentication in Swagger UI**: Click **Authorize** and provide a JWT access token obtained from `POST /api/auth/login` or `POST /api/auth/refresh` (`bearerAuth`, HTTP `Bearer` format).

---

## Standard Error Format (`GlobalExceptionHandler`)

All API exceptions return sanitized JSON without stack traces:

```json
{
  "timestamp": "2026-12-01T00:00:00",
  "status": 400,
  "error": "Validation Failed",
  "message": "Invalid email address format.",
  "fieldErrors": {
    "email": "Invalid email address format."
  }
}
```

| HTTP Status | Trigger |
| :--- | :--- |
| `400 Bad Request` | Bean validation (`@Valid`), illegal arguments, or invalid business transitions |
| `401 Unauthorized` | Invalid/expired JWT access token, revoked refresh token, or failed credentials |
| `403 Forbidden` | Unauthenticated protected route, RBAC denial, cross-tenant access, or project ownership violation |
| `404 Not Found` | Missing requested entity ID |
| `429 Too Many Requests` | Sliding-window login/reset rate limit exceeded (`Retry-After` header set) |

---

## Core Endpoint Groups

### Authentication (`/api/auth`)
- `POST /api/auth/login` — Authenticates via `username`, `email`, or `employeeId` + password; returns `token` (access JWT), `refreshToken`, `expiresIn`, `refreshExpiresIn`, and workspace `memberships`.
- `POST /api/auth/refresh` — Validates and rotates `refreshToken`; issues new access JWT + replacement refresh token (revokes entire user token family on replay detection).
- `POST /api/auth/logout` — Revokes provided refresh token (or all devices if `allDevices: true`).
- `POST /api/auth/register-organization` — Onboards a new multi-tenant organization and owner account.
- `GET /api/auth/activate/verify`, `POST /api/auth/activate` — Validates invite token and activates employee account.
- `POST /api/auth/password-reset/request`, `GET /api/auth/password-reset/verify`, `POST /api/auth/password-reset/confirm`, `POST /api/auth/change-password`.

### Projects & Tasks (Tenant-Scoped + Paginated)
- `GET /api/projects`, `GET /api/projects/{id}`, `POST /api/projects`, `PUT /api/projects/{id}`, `DELETE /api/projects/{id}`
- `GET /api/projects/search?status=&priority=&q=&page=0&size=20&sortBy=id&sortDir=asc` — Paginated `PagedModel<ProjectDto>`
- `GET /api/tasks`, `GET /api/tasks/{id}`, `POST /api/tasks`, `PUT /api/tasks/{id}`, `DELETE /api/tasks/{id}`
- `GET /api/tasks/search?projectId=&status=&priority=&q=&page=0&size=20&sortBy=id&sortDir=asc`

### Scheduling, CPM, Conflicts & Optimization
- `GET /api/projects/{id}/schedule` — Complete project schedule + conflicts
- `POST /api/projects/{id}/schedule/recalculate` — DAG topological sort & delay ripple recalculation
- `GET /api/projects/{id}/critical-path` — Early/late start & finish, total slack, and critical path chains
- `GET /api/projects/{id}/schedule-analysis` — Feasibility status (`feasible`, `infeasibilityReasons`), comprehensive conflicts (overlap, capacity, availability, dependency, deadline), and CPM breakdown
- `GET /api/projects/{id}/conflicts` — Active resource overlap and capacity conflicts with severity & recommendations
- `GET /api/projects/{id}/gantt` — Gantt timeline payload
- `POST /api/projects/{id}/baseline`, `GET /api/projects/{id}/baseline` — Freeze & compare schedule baselines
- `POST /api/projects/{id}/optimization/runs`, `POST /api/recommendations/{id}/approve|reject|apply`

### Resource Assignments & Dependencies
- `GET|POST /api/tasks/{taskId}/assignments`, `DELETE /api/assignments/{id}` — Pessimistic lock + availability + `<= 100%` capacity protection
- `GET|POST /api/tasks/{taskId}/dependencies`, `GET /api/tasks/{taskId}/dependency-details`, `DELETE /api/dependencies/{id}` — Supports `FINISH_TO_START`, `START_TO_START`, `FINISH_TO_FINISH`, `START_TO_FINISH` with cycle detection

### Workforce, Clients, Vendors, Cost, Deliverables, AI & Observability
- `/api/workers/**`, `/api/clients/**`, `/api/vendors/**`, `/api/vendors/import/**`
- `/api/projects/{id}/budget/**`, `/api/projects/{id}/cost-summary`, `/api/projects/{id}/quotations`, purchase orders & expenses
- `/api/projects/{id}/deliverables/**`, `/api/deliverables/{id}/documents/**`, approvals & gates
- `GET /api/projects/{projectId}/assistant/status`, `POST /api/projects/{projectId}/assistant/messages`, `POST /api/projects/{projectId}/assistant/scenarios`, `GET|DELETE /api/projects/{projectId}/assistant/history`
- `/api/health`, `/actuator/health`, `/actuator/health/readiness`, `/actuator/health/liveness`, `/actuator/metrics` (`ADMIN`+)
