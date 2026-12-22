# Testing Guide & Verification Suite
## SYNCORA — Project Resource Allocation & Scheduling System

This document records the automated test suites, mathematical validation proofs, synthetic scheduling benchmarks, and Docker end-to-end verification results across the backend, AI/ML microservice, frontend, and production container stack.

---

## 1. Verified Test Summary (Current Mainline Verification)

| Layer | Suite / Command | Scope Covered | Executed | Passed | Skipped / Failed | Notes / Coverage |
| :--- | :--- | :--- | :---: | :---: | :---: | :--- |
| **Backend (Full + Testcontainers)** | `.\mvnw.cmd test-compile verify -B` (Windows) / `./mvnw test-compile verify -B` (Unix) | Unit, MockMvc, security, multi-tenancy, scheduling, cost management, deliverables, email/calendar integrations, `PostgresTestcontainersIntegrationTest` | 206 | **206** | 0 | **83.42% JaCoCo Line Coverage** (`7,779 / 9,325` lines) |
| **PostgreSQL 16 CI Suite** | `mvn test -Dsurefire.excludedGroups=none -Dtest=PostgresCiIntegrationTest,PostgresTestcontainersIntegrationTest` against `postgres:16-alpine` | Flyway `V1`–`V17` schema migrations on PostgreSQL 16.16, transactional persistence, constraints | 4 | **4** | 0 | Verified against `postgres:16-alpine` container (`syncora_ci`) |
| **AI & ML Service** | `python -m pytest tests -v --tb=short` (in `ai-service/`) | Health/readiness, grounded Q&A, prompt injection filters, timeout/error fallbacks, ML pipeline, `>= 100` sample gate | 17 | **17** | 0 | Python 3.12 + FastAPI + Scikit-Learn (`ruff` configured in `pyproject.toml`, runs in CI) |
| **Frontend Unit & Component** | `npm test` (`vitest run`) | Authentication workflows, demo/prod separation, CPM client calculations, responsive UI | 8 | **8** | 0 | 4 test files passed |
| **Frontend Static Checks** | `npm run lint` (`tsc --noEmit && eslint src`) | Strict TypeScript typing + ESLint + React Hooks rules | — | **PASS** | 0 errors | 0 TypeScript errors, 0 ESLint errors (121 non-blocking warnings) |
| **Frontend Production Build** | `npm run build` | Production TypeScript compile + Vite bundle (`VITE_DEMO_MODE` unset) | — | **PASS** | 0 | Clean bundle built in `24.40 s` |
| **End-to-End Browser (Docker)** | `npm run test:e2e` against `http://127.0.0.1:8088` | Login, project/task creation, dependency linking, CPM recalculation, critical path, offline banner, settings, sign out + 7-viewport overflow checks (`1920x1080` to `360x800`) | 2 | **2** | 0 | Executed against live production Docker Compose stack (PostgreSQL 16 + Backend + AI + Nginx) |

---

## 2. Backend Coverage Breakdown (`backend/target/site/jacoco/jacoco.xml`)

Measured immediately after the 206-test `verify` run using JaCoCo `0.8.12` (minimum enforcement gate: `80%` line coverage):

| Metric | Covered / Total | Percentage |
| :--- | :---: | :---: |
| **Lines** | `7,779 / 9,325` | **83.42%** |
| **Branches** | `2,841 / 5,193` | **54.71%** |
| **Instructions** | `36,712 / 46,409` | **79.11%** |
| **Methods** | `868 / 1,161` | **74.76%** |
| **Classes** | `166 / 174` | **95.40%** |

---

## 3. Docker Production Stack Smoke Verification

Verified using `docker compose -p syncora-verify -f docker-compose.prod.yml up -d --build`:

- **Container Health & Non-Root Users**:
  - `syncora-backend-prod`: Healthy, running as non-root `uid=100(syncora)`.
  - `syncora-ai-prod`: Healthy, running as non-root `uid=999(syncora)`.
  - `syncora-frontend-prod`: Healthy, running as non-root `uid=101(nginx)`.
  - `syncora-postgres-prod`: Healthy (`postgres:16-alpine`), Flyway `V1`–`V17` all marked `success = t`.
- **Network Isolation & Security**:
  - Only Nginx port `8088 -> 8080` published externally; PostgreSQL (`5432`), Backend (`8080`), and AI Service (`8000`) remained strictly on the internal Docker bridge network.
  - Missing `APP_JWT_SECRET` caused fail-fast backend startup exit (`exit 1`) via `ProdSecurityValidator`.
  - Production Swagger UI (`/api/swagger-ui/index.html`) returned `403 Forbidden` when `SWAGGER_UI_ENABLED=false`.
- **Reverse Proxy, SPA Routing & Persistence**:
  - `GET /healthz` returned `200 OK`; `GET /projects` SPA fallback returned `200`; `GET /api/health` returned `{"status":"UP"}`; internal `/actuator/health/readiness` returned `{"status":"UP"}`; internal AI `/ready` returned `{"ready":true,"provider":"mock","ml_model_loaded":true}`.
  - Data created during Playwright E2E persisted across `docker compose restart postgres backend`.

---

## 4. Synthetic Scheduling Benchmark Results

Executed by `SchedulingEdgeCasesAndBenchmarkTest` on **13th Gen Intel(R) Core(TM) i5-13420H**, **15.7 GB RAM**, **Eclipse Temurin Java 21.0.2**:

| Dataset Size | Total Wall Time | CPM & Topological Sort | Conflict Detection | Heap Delta | Conflicts Flagged | Critical Tasks |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **100 tasks** | 19.97 ms | 6.05 ms | 13.92 ms | 1.09 MB | 188 | 18 |
| **500 tasks** | 142.53 ms | 14.35 ms | 128.17 ms | 15.99 MB | 5,928 | 98 |
| **1,000 tasks** | 206.49 ms | 26.17 ms | 180.32 ms | 62.97 MB | 24,353 | 198 |
| **5,000 tasks** | 2,020.66 ms | 132.18 ms | 1,888.47 ms | 325.96 MB | 621,753 | 998 |

---

## 5. Mathematical & Security Suites Included

- **Mathematical CPM & Graph Proofs (`Phase8AlgorithmValidationTest`, `SchedulingAndConflictComprehensiveTest`, `SchedulingEdgeCasesAndBenchmarkTest`)**: Sequential & parallel topological paths, total float computation, all four dependency types (`FS`, `SS`, `FF`, `SF`), delay absorption vs. critical-path push, Kahn's cycle rejection, capacity/availability conflict classification, custom holiday calendars (`WorkingAndTenantCoverageUnitTest`), and empty/disconnected/multi-critical graphs.
- **Security & Multi-Tenancy (`ProductionSecurityAndRefreshTokenTest`, `Phase12MultiTenantIntegrationTest`, `Phase14DeliverablesApprovalIntegrationTest`)**: Refresh token rotation & replay family revocation, brute-force `429` login lockouts, RBAC boundaries, `TenantAuthorizationHelper` cross-org isolation, confidential deliverable `403` enforcement, and anti-self-approval rules.

---

## 6. Reproducible Commands

### Backend (Maven Wrapper — Windows PowerShell)
```powershell
cd backend
.\mvnw.cmd test-compile verify -B
```

### Backend (Linux / macOS)
```bash
cd backend
./mvnw test-compile verify -B
```

### Python AI Service
```powershell
cd ai-service
python -m pytest tests -v --tb=short
```

### Frontend Unit Tests, Lint & Build
```powershell
cd frontend
npm run lint
npm test
npm run build
```

### Docker Full-Stack E2E (Bash / WSL / CI)
```bash
./scripts/docker-smoke-test.sh
```
Or with Node/Playwright against a running stack:
```powershell
cd frontend
$env:PLAYWRIGHT_BASE_URL = "http://127.0.0.1:8088"
npm run test:e2e
```
