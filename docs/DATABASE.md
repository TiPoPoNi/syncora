# Syncora — PostgreSQL Database Design & Optimization Guide

For the visual Mermaid Entity-Relationship diagram and Flyway `V1`–`V17` migration timeline, see [`DATABASE_ER.md`](DATABASE_ER.md).

---

## 1. Engine & Profile Strategy

| Profile | Database Engine | Schema Strategy | Purpose |
| :--- | :--- | :--- | :--- |
| `dev` | H2 (PostgreSQL compatibility mode) or local PostgreSQL | Flyway `V1`–`V17`, `ddl-auto: validate` | Local feature development |
| `test` | H2 in-memory (`MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE`) | Flyway `V1`–`V17`, `ddl-auto: validate`, H2 console disabled | Fast unit & integration suite |
| `prod` | **PostgreSQL 16** | Flyway `V1`–`V17`, `ddl-auto: validate`, H2 console disabled | Production containers & cloud deployments |

---

## 2. Integrity, Constraints & Referential Safety

- **Tenant Isolation Foreign Keys (`V9`+)**: Domain tables (`projects`, `clients`, `workers`, `vendors`, `webhook_subscriptions`, `api_keys`, `organization_holidays`) enforce foreign-key links to `organizations(id)`.
- **Functional Case-Insensitive Uniqueness (`V14`)**: PostgreSQL expression unique indexes enforce case-insensitive uniqueness across `LOWER(username)`, `LOWER(email)`, `UPPER(org_code)`, and `LOWER(slug)`.
- **Consolidated User Preferences (`V17`)**: `notification_preferences` legacy rows were migrated cleanly into the canonical `user_preferences` table (`recommendation_alerts_notify`), eliminating duplicate preference state.
- **Organization Calendar & Holidays (`V17`)**: Configurable weekend patterns (`organizations.weekend_days`), shift hours (`daily_working_hours`), timezones (`time_zone`), and `organization_holidays(organization_id, holiday_date)`.

---

## 3. Concurrency Control & Query Performance

- **Pessimistic Row Locking**: `TaskAssignmentService` and concurrency-sensitive writes lock target rows (`WorkerRepository.findByIdForUpdate`, `VendorRepository.findByIdForUpdate`) via `@Lock(LockModeType.PESSIMISTIC_WRITE)` before performing capacity overlap checks, preventing race-condition over-allocations.
- **Refresh Token Replay & Rotation Locking**: `RefreshTokenRepository.findByTokenHashWithUserForUpdate` acquires a row-level lock during `/api/auth/refresh`, detecting token reuse across concurrent refresh requests and revoking active user sessions safely.
- **N+1 Query Elimination**: Batch `JOIN FETCH` repository methods load task dependencies, assignments, workers, and project relations in constant query counts (`findByTaskProjectIdWithRelations`, `findByWorkerIdWithRelations`, `findBySuccessorTaskProjectIdWithRelations`).
- **Connection Pooling**: HikariCP tuned in `application-prod.yml` (`maximum-pool-size: 20`, `minimum-idle: 5`, `leak-detection-threshold: 10000`, `open-in-view: false`).
- **Pagination & Sorting**: `/api/projects/search` and `/api/tasks/search` expose `Pageable` endpoints returning `PagedModel` DTO projections.
