# System Architecture & Technical Design — Syncora

This document describes the production architecture, scheduling/conflict engines, database strategy, and CI/CD pipelines implemented in **Syncora**.

---

## 1. High-Level System Architecture

```mermaid
flowchart LR
    Client["Web Browser / Mobile Chrome"] -->|HTTPS| Edge["Nginx Reverse Proxy / SPA (:8080)<br/>Static Vite Assets + Security Headers"]
    Edge -->|"/api/*"| Backend["Spring Boot 3.5.6 API (Java 21)<br/>Rate Limiter, JWT Auth, Tenant Filter, RBAC"]

    subgraph Core["Modular Backend Services"]
        direction TB
        Auth["Auth, Refresh Tokens & TokenVersion"]
        Sched["DAG & CPM Scheduling Engine"]
        Conflict["Capacity & Severity Conflict Detector"]
        Opt["Multi-Objective Optimizer"]
        Actuator["Actuator Probes & OpenAPI 3"]
    end

    Backend --> Core
    Core -->|"HikariCP + Flyway V1-V17<br/>Pessimistic Locks"| DB[("PostgreSQL 16<br/>(Internal Network)")]
    Core -->|"Internal HTTP + X-AI-Internal-Token<br/>Retries + Graceful Fallback"| AI["Python 3.12 FastAPI AI Service (:8000)<br/>Context Assistant & Scikit-Learn ML"]
```

---

## 2. Scheduling, Conflict Detection & Optimization Flow

```mermaid
flowchart TD
    Tasks["Project Tasks + Dependencies"] --> Graph["DependencyGraph & Cycle Check"]
    Graph -->|Cycle Detected| Err["Throw IllegalStateException (400)"]
    Graph -->|Valid DAG| Sort["Priority-Aware TopologicalSorter<br/>(Priority -> Deadline -> ID)"]
    Sort --> Forward["Forward Pass Scheduling Engine<br/>(FS / SS / FF / SF + Working Calendar)"]
    Forward --> CPM["CriticalPathService<br/>(ES, EF, LS, LF, Total Slack)"]
    CPM --> Feasibility["Deadline & Availability Feasibility Check"]
    Feasibility --> Conflicts["ConflictDetector<br/>(Capacity > 100%, Unavailable Worker, Dependency, Deadline)"]
    Conflicts --> Optimizer["Multi-Objective Optimizer<br/>(BALANCED, MINIMUM_DURATION, MINIMUM_OVERLOAD, MINIMUM_COST)"]
```

---

## 3. Production CI/CD Pipeline Architecture (`.github/workflows/ci.yml`)

```mermaid
flowchart LR
    Push["Push / Pull Request (main)"] --> BE["Backend Test + JaCoCo >= 80% (Java 21)"]
    Push --> PG["PostgreSQL 16 CI + Testcontainers Verify"]
    Push --> AI["Python Ruff + Pytest (Python 3.12)"]
    Push --> FE["Frontend ESLint, TSC, Vitest & Vite Build (Node 22)"]
    Push --> CVE["Trivy Dependency Vulnerability Scan"]

    BE & AI & FE --> E2E["Playwright Chromium Full-Stack E2E"]
    BE & PG & AI & FE & E2E & CVE --> Docker["Docker Multi-Stage Builds + Compose Validate + Trivy Image Scan"]
    Docker -->|"main + ENABLE_GHCR_PUBLISH"| GHCR["Push Tagged Images to GHCR"]
    GHCR -->|"production approval + ENABLE_PROD_DEPLOY"| Deploy["Deploy Webhook + Post-Deploy Readiness Check"]
```

---

## 4. Security & Multi-Tenancy Architecture

- **Fail-Closed Multi-Tenancy & API Scopes**: `TenantAuthorizationHelper` resolves and enforces organization boundaries across domain services, blocking ordinary users from fallback cross-tenant queries, while `@apiScope.has(...)` validates API key scopes without granting implicit administrator roles.
- **Stateless Bearer Auth + Session Version + Rotated Refresh Tokens**: Access JWTs include HMAC-SHA256 signatures, `typ: "access"`, and `tv` (`token_version`) claims invalidated immediately upon password change, reset, member suspension, or global logout. Refresh tokens are SHA-256 hashed in `refresh_tokens` with pessimistic-write rotation and replay detection.
- **Role Hierarchy & Ownership**: `RoleAuthorityMapper` expands `ADMIN`, `PROJECT_MANAGER`, `TEAM_MEMBER` (`WORKER`), `CLIENT`, and `VENDOR`, while `ProjectAuthorizationService` enforces project manager assignment and team-member task assignment boundaries.
- **Database Integrity**: All production schemas run exclusively through versioned Flyway SQL/Java migrations (`V1`–`V17`) with `ddl-auto: validate` and H2 console disabled outside `dev`. For entity schemas, see [`docs/DATABASE_ER.md`](DATABASE_ER.md).
