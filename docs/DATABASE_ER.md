# Syncora — PostgreSQL Database Schema & Entity-Relationship Architecture

Syncora uses **PostgreSQL 16** in production (and H2 with `MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE` in `dev`/`test` profiles) managed by **Flyway** versioned migrations (`V1` through `V17`). Hibernate runs exclusively with `spring.jpa.hibernate.ddl-auto=validate` and `spring.jpa.open-in-view=false`.

## Entity-Relationship Diagram

```mermaid
erDiagram
    ORGANIZATIONS ||--o{ ORGANIZATION_MEMBERSHIPS : has
    USERS ||--o{ ORGANIZATION_MEMBERSHIPS : joins
    USERS ||--o{ REFRESH_TOKENS : holds
    ORGANIZATIONS ||--o{ REFRESH_TOKENS : scopes
    ORGANIZATIONS ||--o{ CLIENTS : owns
    ORGANIZATIONS ||--o{ WORKERS : employs
    ORGANIZATIONS ||--o{ VENDORS : partners
    ORGANIZATIONS ||--o{ PROJECTS : contains

    CLIENTS ||--o{ PROJECTS : sponsors
    USERS ||--o{ PROJECTS : manages
    USERS ||--o| WORKERS : linked_account

    PROJECTS ||--o{ TASKS : breaks_down
    TASKS ||--o{ TASK_DEPENDENCIES : predecessor
    TASKS ||--o{ TASK_DEPENDENCIES : successor
    TASKS ||--o{ TASK_ASSIGNMENTS : allocates
    WORKERS ||--o{ TASK_ASSIGNMENTS : assigned_to
    VENDORS ||--o{ TASK_ASSIGNMENTS : contracted_for

    TASKS ||--o{ TASK_DELAYS : records
    PROJECTS ||--o{ PROJECT_BASELINES : snapshots
    TASKS ||--o{ TASK_BASELINES : tracks
    PROJECTS ||--o{ OPTIMIZATION_RUNS : executes
    OPTIMIZATION_RUNS ||--o{ OPTIMIZATION_RECOMMENDATIONS : proposes
    PROJECTS ||--o{ OPTIMIZATION_AUDIT_LOGS : audits
    PROJECTS ||--o{ ASSISTANT_CHAT_MESSAGES : logs

    PROJECTS ||--o{ PROJECT_BUDGETS : budgets
    PROJECTS ||--o{ DELIVERABLES : produces
    TASKS ||--o{ TASK_APPROVAL_GATES : gates
    ORGANIZATIONS ||--o{ WEBHOOK_SUBSCRIPTIONS : configures
    ORGANIZATIONS ||--o{ API_KEYS : issues
    ORGANIZATIONS ||--o{ ORGANIZATION_HOLIDAYS : observes
```

## Flyway Migration History

| Migration | Description |
| :--- | :--- |
| `V1__init.sql` | Core tables (`users`, `clients`, `workers`, `vendors`, `projects`, `tasks`) and seed baseline users |
| `V2__scheduling_engine.sql` | Scheduling columns, `task_dependencies`, `task_assignments`, initial sample tasks |
| `V3__cpm_baseline_delays.sql` | `project_baselines`, `task_baselines`, `task_delays` for CPM variance and delay propagation |
| `V4__schedule_optimization.sql` | `optimization_runs`, `optimization_recommendations`, `optimization_audit_logs` |
| `V5__ai_assistant.sql` | `assistant_chat_messages` scoped per project and user |
| `V6__performance_indexes.sql` | Task, dependency, assignment, baseline, optimization, and chat query indexes |
| `V7__historical_analytics_and_outcomes.sql` | Historical project completion outcomes and ML/delay accuracy metrics |
| `V8__workflow_notifications_and_preferences.sql` | Notifications and user notification preferences |
| `V9__multi_tenant_organizations.sql` | Multi-tenant `organizations`, `organization_memberships`, tenant FKs and composite indexes |
| `V10__budget_procurement_cost_management.sql` | Project budgets, cost items, vendor invoices, resource cost tracking |
| `V11__deliverables_documents_approval_workflows.sql` | Deliverables, approval gates, document links |
| `V12__external_integrations_interoperability.sql` | Calendar OAuth links, webhook subscriptions/deliveries, scoped API keys |
| `V13__organization_managed_auth_and_provisioning.sql` | Org codes, employee IDs, invitation tokens, account lockout and password reset columns |
| `V14__globally_unique_case_insensitive_usernames.java` | Functional PostgreSQL unique indexes on `LOWER(username)`, `LOWER(email)`, `UPPER(org_code)`, `LOWER(slug)` |
| `V15__profile_change_requests_and_user_preferences.sql` | Profile approval requests and UI preferences |
| `V16__refresh_tokens_security_and_indexes.sql` | `refresh_tokens` store and composite indexes for conflict detection and N+1 elimination |
| `V17__preferences_consolidation_holidays_and_security.sql` | `users.token_version`, `organization_holidays` & weekend/timezone columns, `schedule_alternatives.proposed_vendor_substitutions`, and consolidation into `user_preferences` |

## Production PostgreSQL Practices

- **Strict Schema Validation**: `ddl-auto: validate` prevents Hibernate from mutating production schemas implicitly; Flyway owns every DDL change.
- **Connection Pooling**: HikariCP configured in `application-prod.yml` (`maximum-pool-size: 20`, `minimum-idle: 5`, `leak-detection-threshold: 10000`).
- **Concurrency & Locking**: Resource allocation writes acquire `PESSIMISTIC_WRITE` row locks on the target `Worker` / `Vendor` (`findByIdForUpdate`) inside `@Transactional` boundaries to prevent concurrent over-allocation.
- **H2 Console Disabled**: `spring.h2.console.enabled: false` in `test` and `prod` profiles.
