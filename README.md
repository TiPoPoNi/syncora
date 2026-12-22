<div align="center">

<a href="docs/assets/syncora-banner.png">
  <img src="docs/assets/syncora-banner.png" alt="SYNCORA — Project Resource Allocation &amp; Scheduling System" width="100%" />
</a>

# SYNCORA

### *Plan. Coordinate. Deliver.*

**Full-Stack Multi-Tenant Project Scheduling, Resource Optimization, Cost Control &amp; Operations Platform**

[![CI Pipeline](https://github.com/TiPoPoNi/syncora/actions/workflows/ci.yml/badge.svg)](https://github.com/TiPoPoNi/syncora/actions/workflows/ci.yml)
[![Live Demo](https://img.shields.io/badge/Live%20Demo-GitHub%20Pages-0EA5E9?style=flat&logo=googlechrome&logoColor=white)](https://tipoponi.github.io/syncora/)
[![License: MIT](https://img.shields.io/badge/License-MIT-F59E0B.svg)](LICENSE)
[![Java 21](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)](backend/pom.xml)
[![Spring Boot 3.5.6](https://img.shields.io/badge/Spring%20Boot-3.5.6-6DB33F?logo=springboot&logoColor=white)](backend/pom.xml)
[![React 18.2](https://img.shields.io/badge/React-18.2-61DAFB?logo=react&logoColor=black)](frontend/package.json)
[![TypeScript 5.2](https://img.shields.io/badge/TypeScript-5.2-3178C6?logo=typescript&logoColor=white)](frontend/package.json)
[![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)](docker-compose.prod.yml)
[![FastAPI](https://img.shields.io/badge/FastAPI-0.110+-009688?logo=fastapi&logoColor=white)](ai-service/requirements.txt)

[Explore Live Interactive Demo](https://tipoponi.github.io/syncora/) &nbsp;&bull;&nbsp; [Architecture](docs/ARCHITECTURE.md) &nbsp;&bull;&nbsp; [Screenshot Gallery](docs/SCREENSHOTS.md) &nbsp;&bull;&nbsp; [API Docs](docs/API.md) &nbsp;&bull;&nbsp; [Report Issue](https://github.com/TiPoPoNi/syncora/issues/new/choose)

</div>

---

## Executive Dashboard Preview

<a href="docs/screenshots/02-executive-dashboard.png">
  <img src="docs/screenshots/02-executive-dashboard.png" alt="SYNCORA Executive Dashboard — Active portfolio KPIs, resource workload balance, and project health" width="100%" />
</a>

---

## Overview

**SYNCORA** (*Project Resource Allocation & Scheduling System*) is a deterministic full-stack project operations platform designed to solve cross-project scheduling bottlenecks, hidden resource double-booking, cascading dependency slippage, and financial cost variance.

### Who It Serves & Core Problem Solved
- **Engineering & Delivery Teams**: Eliminates manual spreadsheet scheduling where parallel dependencies, worker capacities, and vendor delays silently break commitments.
- **Project Managers**: Automates Directed Acyclic Graph (DAG) cycle detection, Critical Path Method (CPM) date calculations, conflict discovery across concurrent projects, and multi-objective rescheduling proposals.
- **Executives & Operations Leads**: Consolidates portfolio health, baseline vs. forecast variance, budget vs. purchase order commitments, deliverable stage-gate approvals, and governed historical ML delay risk into one workspace.

---

## Live Interactive Demonstration

**[https://tipoponi.github.io/syncora/](https://tipoponi.github.io/syncora/)**

The GitHub Pages site runs an isolated **static client-side demonstration workspace (`Nexora Technologies`, code `NEX`)** seeded with realistic synthetic projects, tasks, dependencies, conflicts, budgets, deliverables, and interactive client-side CPM calculations.

| Mode | Environment Flag | Authentication & Persistence | AI / Email / Calendar Behavior |
| :--- | :--- | :--- | :--- |
| **Static GitHub Pages Demo** | `VITE_DEMO_MODE=true` | Client-side mock API + synthetic Nexora workspace (`NEX`), resettable anytime from the login/demo controls | Client-side CPM scheduling + simulated AI/OAuth previews |
| **Full-Stack Production Build** | `VITE_DEMO_MODE` unset | Spring Boot REST API + PostgreSQL 16 (`Flyway V1–V17`), real JWT/refresh-token rotation, fail-closed API error banners (zero mock fallback) | Python FastAPI microservice, Spring Mail SMTP, Google/Outlook OAuth 2.0 providers |

---

## Key Features

### Implemented Deterministic & Full-Stack Capabilities
- **Project Management**: Multi-project portfolio CRUD, status tracking (`PLANNING`, `ACTIVE`, `COMPLETED`, `DELAYED`), priority filters, baseline deadline freezes, and paginated search.
- **Dependency-Aware Task Scheduling**: DAG precedence modeling across all four dependency relationships (**FS**, **SS**, **FF**, **SF**), Kahn's topological sorting with cycle rejection, interactive drag-and-resize Gantt chart, and configurable working-day calendars (organization work weeks, holidays, and worker blocked dates).
- **Critical Path Analysis & Delay Propagation**: Forward/backward CPM pass computing Earliest/Latest Start & Finish ($ES, EF, LS, LF$), total float/slack, critical path chain isolation, and recursive downstream ripple impact analysis.
- **Resource Allocation & Conflict Detection**: Stable task-ID overlap detection across concurrent projects, daily worker capacity & availability validation, pessimistic database row locking (`PESSIMISTIC_WRITE`) to prevent concurrent double-booking, and severity classification (`HIGH`, `MEDIUM`, `LOW`).
- **Schedule Optimization (Heuristic)**: Multi-objective candidate generator and hard-constraint evaluator scoring proposed start-date shifts and worker/vendor substitutions by duration, overload, cost, and churn, gated behind explicit PM approval and transactional audit logs.
- **Financial & Procurement Governance**: `BigDecimal` baseline budgets, immutable approved revisions, vendor quotes, purchase order lifecycles (`DRAFT` &rarr; `APPROVED` &rarr; `PARTIALLY_DELIVERED` &rarr; `DELIVERED`), over-delivery quantity guards, delivery challans, and cost variance breakdowns.
- **Deliverables & Stage-Gate Approvals**: Versioned artifact uploads outside the web root with SHA-256 checksums, mandatory task-completion gates, anti-self-approval rules, and confidential client review isolation.
- **Analytics, Reporting & AI Intelligence**: Portfolio KPI scorecard, formula-safe CSV / `.ics` exports, read-only FastAPI scheduling assistant with prompt-injection sanitization, non-persistent What-If slippage simulation, and a Scikit-Learn task-outcome ML pipeline gated at $\ge 100$ validated records.
- **Multi-Tenancy, Security & Integrations**: Fail-closed `TenantAuthorizationHelper`, global `LOWER(username)` uniqueness, RBAC (`ORGANIZATION_OWNER`/`ADMIN`, `PROJECT_MANAGER`, `WORKER`/`TEAM_MEMBER`, `CLIENT`, `VENDOR`), SHA-256 single-use invitation/reset tokens, refresh-token rotation + replay family revocation, Spring Mail SMTP delivery, SSRF-protected HMAC webhooks, scoped API keys (`prs_live_*`), and OAuth calendar connectors (verified via `MockRestServiceServer`; external live sync requires OAuth app credentials).

---

## Application Screenshots

<details open>
<summary><strong>Core Workspace &amp; Scheduling Visual Walkthrough</strong> — Click any screenshot for full resolution, or inspect all 28 views in <a href="docs/SCREENSHOTS.md">docs/SCREENSHOTS.md</a>.</summary>

<br />

**Interactive Gantt Chart** — Drag/resize scheduling, SVG dependency edges, zoom controls, today line, and critical slack indicators:
<a href="docs/screenshots/07-gantt-chart.png">
  <img src="docs/screenshots/07-gantt-chart.png" alt="SYNCORA Interactive Gantt Chart with SVG dependencies and critical path highlights" width="100%" />
</a>

<br />

<table>
  <tr>
    <th width="50%">Projects Portfolio Ledger</th>
    <th width="50%">Task Management &amp; Progress</th>
  </tr>
  <tr>
    <td><a href="docs/screenshots/03-projects-overview.png"><img src="docs/screenshots/03-projects-overview.png" alt="SYNCORA Projects Overview" width="100%" /></a></td>
    <td><a href="docs/screenshots/05-task-management.png"><img src="docs/screenshots/05-task-management.png" alt="SYNCORA Task Management" width="100%" /></a></td>
  </tr>
  <tr>
    <th>Workforce Capacity &amp; Skills Matrix</th>
    <th>Automated Cross-Project Resource Conflicts</th>
  </tr>
  <tr>
    <td><a href="docs/screenshots/13-workforce-management.png"><img src="docs/screenshots/13-workforce-management.png" alt="SYNCORA Workforce Skills Roster" width="100%" /></a></td>
    <td><a href="docs/screenshots/10-resource-conflicts.png"><img src="docs/screenshots/10-resource-conflicts.png" alt="SYNCORA Resource Conflict Detector" width="100%" /></a></td>
  </tr>
  <tr>
    <th>Multi-Objective Schedule Optimizer</th>
    <th>What-If Delay Impact Simulation</th>
  </tr>
  <tr>
    <td><a href="docs/screenshots/11-schedule-optimization.png"><img src="docs/screenshots/11-schedule-optimization.png" alt="SYNCORA Schedule Optimization Candidates" width="100%" /></a></td>
    <td><a href="docs/screenshots/28-what-if-simulation.png"><img src="docs/screenshots/28-what-if-simulation.png" alt="SYNCORA What-If Delay Simulation" width="100%" /></a></td>
  </tr>
  <tr>
    <th>Budget, PO Commitments &amp; Variance</th>
    <th>Executive Portfolio BI Analytics</th>
  </tr>
  <tr>
    <td><a href="docs/screenshots/15-budget-management.png"><img src="docs/screenshots/15-budget-management.png" alt="SYNCORA Cost & Budget Management" width="100%" /></a></td>
    <td><a href="docs/screenshots/17-portfolio-analytics.png"><img src="docs/screenshots/17-portfolio-analytics.png" alt="SYNCORA Portfolio Analytics" width="100%" /></a></td>
  </tr>
</table>

<br />

<table>
  <tr>
    <th width="33%">Mobile Dashboard (390&times;844)</th>
    <th width="33%">Mobile Projects (390&times;844)</th>
    <th width="33%">Mobile Tasks (390&times;844)</th>
  </tr>
  <tr>
    <td><a href="docs/screenshots/24-mobile-dashboard.png"><img src="docs/screenshots/24-mobile-dashboard.png" alt="SYNCORA Mobile Dashboard" width="100%" /></a></td>
    <td><a href="docs/screenshots/25-mobile-projects.png"><img src="docs/screenshots/25-mobile-projects.png" alt="SYNCORA Mobile Projects" width="100%" /></a></td>
    <td><a href="docs/screenshots/26-mobile-tasks.png"><img src="docs/screenshots/26-mobile-tasks.png" alt="SYNCORA Mobile Tasks" width="100%" /></a></td>
  </tr>
</table>

</details>

<details>
<summary><strong>Additional Operational Views</strong> — Login, Dependencies, CPM Table, Delay Impact, Deliverables, ML Risk, AI Assistant, Integrations, Governance, Settings &amp; Mobile Schedule</summary>

<br />

<table>
  <tr>
    <th width="50%">Login &amp; Multi-Tenant Workspace Sign-In</th>
    <th width="50%">Critical Path Method (CPM) Table</th>
  </tr>
  <tr>
    <td><a href="docs/screenshots/01-login.png"><img src="docs/screenshots/01-login.png" alt="SYNCORA Login Screen" width="100%" /></a></td>
    <td><a href="docs/screenshots/08-critical-path.png"><img src="docs/screenshots/08-critical-path.png" alt="SYNCORA Critical Path Analysis" width="100%" /></a></td>
  </tr>
  <tr>
    <th>Deliverables &amp; Stage-Gate Approvals</th>
    <th>Governed ML Delay Risk &amp; Outcome Tracking</th>
  </tr>
  <tr>
    <td><a href="docs/screenshots/16-deliverables-approvals.png"><img src="docs/screenshots/16-deliverables-approvals.png" alt="SYNCORA Deliverables & Approvals" width="100%" /></a></td>
    <td><a href="docs/screenshots/18-ml-delay-risk.png"><img src="docs/screenshots/18-ml-delay-risk.png" alt="SYNCORA ML Delay Risk" width="100%" /></a></td>
  </tr>
  <tr>
    <th>Grounded AI Scheduling Assistant</th>
    <th>OAuth Calendar Sync, Webhooks &amp; API Keys</th>
  </tr>
  <tr>
    <td><a href="docs/screenshots/19-ai-assistant.png"><img src="docs/screenshots/19-ai-assistant.png" alt="SYNCORA AI Assistant" width="100%" /></a></td>
    <td><a href="docs/screenshots/20-integrations-apis.png"><img src="docs/screenshots/20-integrations-apis.png" alt="SYNCORA Integrations & API Keys" width="100%" /></a></td>
  </tr>
  <tr>
    <th>Organization &amp; RBAC Governance</th>
    <th>Notifications &amp; Mobile Schedule</th>
  </tr>
  <tr>
    <td><a href="docs/screenshots/21-organization-management.png"><img src="docs/screenshots/21-organization-management.png" alt="SYNCORA Organization Management" width="100%" /></a></td>
    <td><a href="docs/screenshots/27-mobile-schedule.png"><img src="docs/screenshots/27-mobile-schedule.png" alt="SYNCORA Mobile Schedule" width="100%" /></a></td>
  </tr>
</table>

See **[docs/SCREENSHOTS.md](docs/SCREENSHOTS.md)** for the full indexed gallery of all 28 screenshots.

</details>

---

## Technology Stack

| Layer | Technologies &amp; Verified Versions |
| :--- | :--- |
| **Frontend** | React `18.2.0`, TypeScript `5.2.2`, Vite `5.2.0`, React Router DOM `6.22.3`, Axios `1.6.8`, Tailwind CSS `3.4.3`, Lucide React `0.368.0`, `i18next` `26.5.4` |
| **Backend** | Java `21` (Temurin `21.0.2`), Spring Boot `3.5.6`, Spring Security, Spring Data JPA / Hibernate, Spring Mail, Maven Wrapper (`mvnw` / `mvnw.cmd`), Springdoc OpenAPI `2.8.8` |
| **Database &amp; Migrations** | PostgreSQL `16` (`postgres:16-alpine`), Flyway (`V1`–`V17`), H2 (`MODE=PostgreSQL` strictly for `test`/local dev profiles) |
| **Authentication &amp; Security** | HMAC-SHA256 JWT (`jjwt` `0.11.5`), SHA-256 Refresh Token Rotation + Replay Family Revocation, BCrypt, Scoped API Keys, Brute-Force Lockout (`429`) |
| **AI &amp; ML Service** | Python `3.12`, FastAPI `&gt;=0.110.0`, Uvicorn `&gt;=0.28.0`, Pydantic `&gt;=2.6.0`, HTTPX `&gt;=0.27.0`, Scikit-Learn `&gt;=1.4.0`, NumPy `&gt;=1.26.0` |
| **Testing &amp; Quality** | JUnit 5, Mockito, MockMvc, Testcontainers (`postgres:16-alpine`), JaCoCo `0.8.12`, Vitest `2.1.8`, React Testing Library `16.1.0`, Playwright `1.66.1`, Pytest `&gt;=8.0.0`, ESLint `10.17.0`, Ruff |
| **DevOps &amp; Hosting** | Multi-stage Docker (`nginx:1.27-alpine`, Eclipse Temurin JRE 21, `python:3.12-slim`), Docker Compose, GitHub Actions CI/CD, GitHub Pages, Render (`render.yaml`) |

---

## System Architecture

```mermaid
flowchart LR
    U[Browser / Mobile Client] -->|HTTPS / Port 8080| NGX[Nginx Reverse Proxy &amp; SPA]
    NGX -->|Static Bundle| SPA[React 18 + TypeScript]
    NGX -->|/api/*| API[Spring Boot 3.5.6 REST API]

    subgraph Core Backend [Java 21 Monolith]
        AUTH[JWT + Refresh + TenantFilter]
        CPM[DAG / CPM / Optimizer / Conflict Engine]
        COST[Budgets / POs / Deliverables / Mail / OAuth]
        API --> AUTH --> CPM
        AUTH --> COST
    end

    API -->|JDBC + PESSIMISTIC_WRITE + Flyway V1-V17| PG[(PostgreSQL 16)]
    API -->|X-AI-Internal-Token / Read-Only JSON| AI[FastAPI AI &amp; ML Service]
    AI --> ML[(Scikit-Learn Outcome Pipeline)]
    GHP[GitHub Pages Static Demo] -.->|VITE_DEMO_MODE=true| U
```

For sequence diagrams, module boundaries, and CI/CD pipelines, see **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)**, **[docs/adr/ADR-001-deterministic-cpm-engine.md](docs/adr/ADR-001-deterministic-cpm-engine.md)**, and **[docs/adr/ADR-002-trusted-ai-service-boundary.md](docs/adr/ADR-002-trusted-ai-service-boundary.md)**.

---

## Core Scheduling Algorithms &amp; Benchmarks

### Implemented Graph &amp; Optimization Pipeline
1. **DAG Construction &amp; Cycle Rejection (`Kahn's Algorithm`)**: $O(V + E)$ topological ordering rejects any circular dependency chain (`400 Conflict`) before schedule calculation proceeds.
2. **All Four Precedence Modes (`FS`, `SS`, `FF`, `SF`)**: Forward pass computes Earliest Start ($ES$) and Earliest Finish ($EF$); backward pass computes Latest Start ($LS$), Latest Finish ($LF$), and Total Float ($\text{Float} = LS - ES$). Zero-float tasks form the Critical Path.
3. **Working-Day Arithmetic (`WorkingDayCalculator`)**: Advances dates using configurable organization work weeks, holidays, and worker blocked availability records (`V17`).
4. **Delay Ripple Propagation**: Simulates or persists schedule slippage across downstream successors while contrasting forecasts against frozen project baselines.
5. **Heuristic Schedule Optimization**: Evaluates bounded alternative start offsets and worker/vendor substitutions under hard skill/capacity/holiday checks, ranking feasible candidates by project duration, resource overload, cost, or balanced score.

#### Worked Scheduling Example
```text
Task A (2d, critical) ──FS──► Task C (2d, depends on A &amp; B) ──► Finish Day 7
Task B (5d, critical) ───────▲   (A finishes Day 2, waits for B Day 5 ⟹ Float_A = 3d)
```

### Synthetic Scheduling Benchmarks (`SchedulingEdgeCasesAndBenchmarkTest`)
Measured on **13th Gen Intel(R) Core(TM) i5-13420H**, **15.7 GB RAM**, **Java 21.0.2**:

| Tasks | Total Wall Time | CPM &amp; Topological Schedule | Resource Conflict Scan | Heap Delta | Conflicts Detected | Critical Tasks |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **100** | `19.97 ms` | `6.05 ms` | `13.92 ms` | `1.09 MB` | 188 | 18 |
| **500** | `142.53 ms` | `14.35 ms` | `128.17 ms` | `15.99 MB` | 5,928 | 98 |
| **1,000** | `206.49 ms` | `26.17 ms` | `180.32 ms` | `62.97 MB` | 24,353 | 198 |
| **5,000** | `2,020.66 ms` | `132.18 ms` | `1,888.47 ms` | `325.96 MB` | 621,753 | 998 |

> Topological CPM scaling remains linear ($132.18\text{ ms}$ at 5,000 tasks), while densely overlapping worker assignments cause quadratic $O(n_w^2)$ overlap comparisons at synthetic scale. See **[docs/ALGORITHMS.md](docs/ALGORITHMS.md)**.

---

## Database Design

SYNCORA uses shared-schema multi-tenancy partitioned by `organization_id` across PostgreSQL tables managed exclusively via Flyway migrations **`V1` through `V17`** (`spring.jpa.hibernate.ddl-auto=validate` in production). Concurrent resource allocation acquires `PESSIMISTIC_WRITE` row locks on the target worker before checking overlapping date windows.

```mermaid
erDiagram
    ORGANIZATIONS ||--o{ USERS : employs
    ORGANIZATIONS ||--o{ PROJECTS : isolates
    ORGANIZATIONS ||--o{ WORKERS : staffs
    PROJECTS ||--o{ TASKS : contains
    PROJECTS ||--o{ PROJECT_BUDGETS : tracks
    PROJECTS ||--o{ DELIVERABLES : governs
    TASKS ||--o{ TASK_DEPENDENCIES : precedes
    TASKS ||--o{ TASK_ASSIGNMENTS : schedules
    WORKERS ||--o{ TASK_ASSIGNMENTS : fulfills
    TASKS ||--o{ RESOURCE_CONFLICTS : triggers
```

See **[docs/DATABASE_ER.md](docs/DATABASE_ER.md)** and **[docs/DATABASE.md](docs/DATABASE.md)** for full column definitions, indexes, `V17` preference consolidation, and backup/restore guidance.

---

## AI &amp; Machine Learning Pipeline

- **Zero Direct DB Access**: The FastAPI microservice runs statelessly and receives only sanitized, tenant-scoped JSON snapshots authenticated via `X-AI-Internal-Token`. Deterministic date arithmetic stays inside the Java scheduling engine.
- **Outcome ML Governance Gate (`>= 100` Samples)**: Completed tasks record actual variance and delay causes in `task_outcome_records`. Scikit-Learn training builds time-ordered features (preventing temporal leakage), logs evaluation metrics (`MAE`, `RMSE`, `Precision`, `Recall`, `F1`), and refuses to promote predictive ML scoring until at least **100** validated outcome records exist—falling back safely to deterministic rule heuristics beforehand.

See **[docs/AI_ML.md](docs/AI_ML.md)** and **[docs/ml_delay_prediction.md](docs/ml_delay_prediction.md)** for architecture, endpoints, and constraints.

---

## API Documentation

Swagger UI (`/swagger-ui/index.html`) and OpenAPI JSON (`/v3/api-docs`) are enabled automatically in `dev` mode and **disabled by default (`403 Forbidden`) in production** unless explicitly enabled (`SWAGGER_UI_ENABLED=true`).

### Example Authentication &amp; Schedule Request
```bash
# Authenticate (returns accessToken + refreshToken)
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","organizationCode":"ACM","password":"<your-password>"}'

# Recalculate Critical Path Schedule for Project 1
curl -X POST http://localhost:8080/api/projects/1/schedule/recalculate \
  -H "Authorization: Bearer <accessToken>"
```

Full endpoint catalog, payload shapes, pagination parameters (`?page=0&size=20&sort=id,desc`), and error schemas are documented in **[docs/API.md](docs/API.md)**.

---

## Project Directory Structure

```text
project-resource-scheduling-system/
├── .github/
│   ├── ISSUE_TEMPLATE/                # Bug report & feature request templates
│   ├── workflows/                     # ci.yml (full test/PG/E2E/Trivy), deploy-pages.yml
│   └── PULL_REQUEST_TEMPLATE.md
├── ai-service/
│   ├── app/                           # FastAPI routes, ML pipeline, providers, schemas
│   ├── tests/                         # 17 Pytest suites (health, ML gate, security)
│   ├── Dockerfile                     # Non-root Python 3.12-slim production image
│   ├── pyproject.toml                 # Ruff + Pytest configuration
│   └── requirements.txt
├── backend/
│   ├── .mvn/wrapper/                  # Maven Wrapper properties
│   ├── mvnw / mvnw.cmd                # Cross-platform Maven Wrapper executables
│   ├── pom.xml                        # Java 21, Spring Boot 3.5.6, JaCoCo >= 80% gate
│   ├── Dockerfile                     # Multi-stage Maven build -> non-root JRE 21
│   └── src/
│       ├── main/java/com/prs/         # Controllers, cpm, scheduler, optimization, tenant, security
│       ├── main/resources/            # Spring profiles & Flyway V1-V17 PostgreSQL migrations
│       └── test/java/com/prs/         # 206 JUnit/MockMvc/Testcontainers tests & benchmarks
├── docs/
│   ├── adr/                           # Architecture Decision Records
│   ├── assets/                        # Brand banner & preview visuals
│   ├── screenshots/                   # 28 Playwright-verified UI screenshots (desktop & mobile)
│   └── *.md                           # Architecture, Algorithms, API, ER, Testing, Deployment docs
├── frontend/
│   ├── e2e/                           # Playwright full-stack E2E + 7-viewport suite
│   ├── nginx.conf                     # SPA routing, security headers, /api proxy
│   ├── Dockerfile                     # Multi-stage Node build -> non-root Nginx 1.27
│   ├── eslint.config.js               # TypeScript + React Hooks lint rules
│   ├── playwright.config.ts
│   └── src/                           # Components, pages, context, i18n, services, Vitest specs
├── scripts/
│   ├── capture_screenshots.mjs        # Reproducible Playwright screenshot capture utility
│   ├── docker-smoke-test.sh           # Full production Compose health & persistence check
│   └── measure_performance.js
├── .env.example                       # Sanitized environment variable template
├── docker-compose.yml                 # Local development stack
├── docker-compose.prod.yml            # Production hardened Compose stack
└── render.yaml                        # Render cloud blueprint
```

---

## Installation &amp; Local Setup

### Option 1: Docker Production Stack (Recommended End-to-End)

#### PowerShell (Windows) / Bash (Linux &amp; macOS)
```bash
cp .env.example .env
# Edit .env to provide strong values for POSTGRES_PASSWORD, APP_JWT_SECRET (>=32 chars), and AI_INTERNAL_TOKEN
docker compose -f docker-compose.prod.yml up -d --build
```
The frontend reverse proxy listens on `http://localhost:${FRONTEND_PORT:-8080}` while keeping PostgreSQL (`5432`), Spring Boot (`8080`), and FastAPI (`8000`) isolated inside `syncora_internal`.

### Option 2: Native Multi-Service Development

#### 1. Backend API (Java 21 + Maven Wrapper)
**Windows PowerShell:**
```powershell
cd backend
.\mvnw.cmd spring-boot:run
```
**Linux / macOS:**
```bash
cd backend
./mvnw spring-boot:run
```

#### 2. Python AI Service (Port `8000`)
```bash
cd ai-service
pip install -r requirements.txt
uvicorn app.main:app --host 127.0.0.1 --port 8000
```

#### 3. React Frontend (Port `5173`)
```bash
cd frontend
npm ci
npm run dev
```

*(PostgreSQL migrations `V1`–`V17` execute automatically on startup against PostgreSQL when running with the `prod` or PostgreSQL profiles; local `dev` uses H2 PostgreSQL compatibility mode unless `SPRING_DATASOURCE_URL` targets PostgreSQL.)*

---

## Configuration

| Variable | Purpose | Requirement | Safe Example / Default |
| :--- | :--- | :---: | :--- |
| `POSTGRES_DB` | PostgreSQL database name | Required (Prod) | `syncora` |
| `POSTGRES_USER` | PostgreSQL database user | Required (Prod) | `syncora` |
| `POSTGRES_PASSWORD` | PostgreSQL database password | **Required (Prod)** | `replace-with-strong-postgres-password` |
| `APP_JWT_SECRET` | HMAC-SHA256 signing key (&ge; 32 chars) | **Required (Prod)** | `replace-with-64-char-hex-secret` |
| `AI_INTERNAL_TOKEN` | Shared token authenticating Java &rarr; FastAPI calls | **Required (Prod)** | `replace-with-internal-service-token` |
| `CORS_ALLOWED_ORIGIN` | Comma-separated allowed browser origins | Required (Prod) | `http://localhost:8080` |
| `SWAGGER_UI_ENABLED` | Toggle OpenAPI UI in production | Optional | `false` (default) |
| `LLM_PROVIDER` | AI backend mode (`mock` deterministic fallback or `openai`) | Optional | `mock` |
| `OPENAI_API_KEY` | OpenAI key when `LLM_PROVIDER=openai` | Optional | *Unset in mock mode* |
| `FRONTEND_PORT` | Published host port for Nginx container | Optional | `8080` |
| `VITE_DEMO_MODE` | Enables client-side synthetic demo for static hosting | GitHub Pages only | *Unset in production builds* |

See **[.env.example](.env.example)** and **[DEPLOYMENT.md](DEPLOYMENT.md)** for SMTP mail, Google/Outlook OAuth, and TLS proxy variables.

---

## Testing &amp; Quality Assurance

All verification commands below were executed against the repository codebase prior to final documentation packaging:

| Verification Suite | Command | Observed Result |
| :--- | :--- | :--- |
| **Backend Unit, MockMvc &amp; Testcontainers** | `cd backend && ./mvnw test-compile verify -B` (`.\mvnw.cmd` on Windows) | **206 passed, 0 failed, 0 skipped** &mdash; **83.42% line coverage** (`7,779 / 9,325` lines) via JaCoCo |
| **PostgreSQL 16 CI Suite** | `mvn test -Dsurefire.excludedGroups=none -Dtest=PostgresCiIntegrationTest,PostgresTestcontainersIntegrationTest` | **4 passed, 0 failed, 0 skipped** against real `postgres:16-alpine` (Flyway `V1–V17`) |
| **Python AI/ML Service** | `cd ai-service && python -m pytest tests -v --tb=short` | **17 passed, 0 failed** (`ruff` lint configured in `pyproject.toml`, runs in CI) |
| **Frontend Vitest Suites** | `cd frontend && npm test` | **4 test files passed, 8 tests passed** |
| **Frontend Lint &amp; Typecheck** | `cd frontend && npm run lint` | **0 TypeScript errors, 0 ESLint errors** (121 warnings) |
| **Frontend Production Build** | `cd frontend && npm run build` | Clean bundle built (`24.40 s`), `VITE_DEMO_MODE` unset |
| **Playwright End-to-End &amp; Viewport Audit** | `PLAYWRIGHT_BASE_URL=http://127.0.0.1:8088 npm run test:e2e` | **2 passed, 0 failed** against live Docker Compose stack + `<= 4px` horizontal overflow across **7 viewports** (`1920x1080` to `360x800`) |

Detailed verification breakdowns live in **[docs/TESTING.md](docs/TESTING.md)**.

---

## Deployment

- **Docker Compose Production**: `docker-compose.prod.yml` runs non-root containers (`syncora` UID 100/999, `nginx` UID 101), exposes only Nginx port `8080`, verifies Spring Boot Actuator `/actuator/health/readiness`, persists PostgreSQL volumes across container restarts, and enforces fail-fast secret checks via `ProdSecurityValidator`.
- **Static Portfolio Demo**: `.github/workflows/deploy-pages.yml` builds the frontend with `VITE_DEMO_MODE=true` for GitHub Pages (`https://tipoponi.github.io/syncora/`).
- **Cloud Hosting Runbook**: Full evaluation and configuration templates for GitHub Pages, Render (`render.yaml`), Neon/managed PostgreSQL 16, HTTPS termination, and database rollback procedures are detailed in **[DEPLOYMENT.md](DEPLOYMENT.md)** and **[docs/DEPLOYMENT.md](docs/DEPLOYMENT.md)**.

---

## Key Engineering Decisions

- **Circular Dependencies &amp; Determinism**: Enforces topological sort validation (`Kahn's algorithm`) before forward/backward passes so invalid DAG updates fail transactionally rather than corrupting date schedules.
- **Concurrent Worker Over-Allocation Prevention**: `TaskAssignmentService` acquires pessimistic database row locks (`PESSIMISTIC_WRITE`) before evaluating cross-project overlaps across workers.
- **Multi-Tenant Fail-Closed Enforcement**: `TenantAuthorizationHelper` requires valid active organization membership on every workspace mutation and API-key check, removing implicit default-tenant fallbacks.
- **Environment Isolation**: Separating static demonstration code (`VITE_DEMO_MODE`) from production builds prevents silent demo fallback if the backend API becomes unavailable in production.

---

## Roadmap

### Completed
- [x] Fail-closed multi-tenant RBAC, JWT rotation + replay revocation, and `LOWER(username)` global uniqueness
- [x] Dependency-aware CPM (`FS`/`SS`/`FF`/`SF`), stable task-ID conflict detection, and custom working-day calendars (`V17`)
- [x] Bounded multi-objective optimizer, `BigDecimal` cost/PO governance, and deliverable stage-gate approvals
- [x] PostgreSQL 16 Flyway `V1`–`V17` verification, Docker production stack, Maven Wrapper, `206` backend tests (`83.42%` line cov), `17` Pytest, `8` Vitest, and Playwright E2E suite

### Open / External Configuration
- [ ] Configure external SMTP relay and live Google Calendar / Microsoft Outlook OAuth app credentials in cloud deployment secrets
- [ ] Sweep-line interval conflict detector refactor to eliminate $O(n_w^2)$ comparison overhead at `&gt;5,000` densely assigned tasks (see **[ROADMAP.md](ROADMAP.md)**)

---

## Contributing

Contributions, bug reports, and architecture suggestions are welcome! Please read **[CONTRIBUTING.md](CONTRIBUTING.md)** and **[CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)** before opening a pull request.

---

## License

Licensed under the **[MIT License](LICENSE)** &mdash; Copyright &copy; 2026 Rishi.

---

## Author

**Rishi Anand**  
Computer Science &amp; Engineering Undergraduate &bull; Full-Stack Engineering &bull; Backend Systems &bull; Applied AI/ML

- GitHub: [github.com/TiPoPoNi](https://github.com/TiPoPoNi)
- LinkedIn: [linkedin.com/in/tipo-poni](https://www.linkedin.com/in/tipo-poni/)
- Portfolio: [rishianand.fun](https://rishianand.fun/)

---

<div align="center">
  <em>If you find SYNCORA helpful for studying deterministic scheduling, multi-tenant Spring Boot architecture, or full-stack testing practices, feel free to star the repository or open an issue with feedback.</em>
</div>
