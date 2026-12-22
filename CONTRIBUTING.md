# Contributing Guidelines

Thank you for contributing to **SYNCORA — Project Resource Allocation & Scheduling System** (*Plan. Coordinate. Deliver.*)!

---

## 1. Code Standards & Architecture Guidelines

1. **Deterministic Core Invariant**:
   - All schedule calculations, date projections, CPM forward/backward passes, working-day calendars, and float arithmetic must remain deterministic in the Java backend (`com.prs.scheduler`, `com.prs.cpm`).
   - Do not allow AI services or production frontend components to guess or override deterministic schedule dates without explicit user/manager confirmation.
2. **Hard Constraints**:
   - Any optimization heuristic or candidate generator must validate non-negotiable hard constraints via `CandidateValidator`:
     - Topological cycle prevention (Kahn's algorithm)
     - Working-day precedence constraints across configurable weekends & organization holidays
     - Skill prerequisites matching
     - Worker availability status (`AVAILABLE`) and allocation capacity bounds
     - Completed task immutability
3. **Multi-Tenancy & Security Boundary**:
   - Always resolve tenant scope via `TenantAuthorizationHelper` (fail-closed) and enforce both role permissions (`@PreAuthorize`) and API key scopes (`@apiScope.has(...)`).
   - Keep the Python AI service isolated from direct database credentials; Spring Boot enforces authorization and audit logging.
4. **Error Handling**:
   - Do not leak internal stack traces or secrets to REST API clients. Use `GlobalExceptionHandler` to return sanitized, structured error payloads.

---

## 2. Local Development Setup

### Backend (Java 21 + Maven Wrapper)
```powershell
cd backend
.\mvnw.cmd spring-boot:run
```
On macOS/Linux:
```bash
cd backend
./mvnw spring-boot:run
```

### AI Service (Python 3.12)
```powershell
cd ai-service
$env:PYTHONPATH = "$pwd"
uvicorn app.main:app --port 8000
```

### Frontend (React 18 + TypeScript + Vite)
```powershell
cd frontend
npm ci
npm run dev
```

---

## 3. Running Automated Tests

Before submitting a Pull Request, verify that all checks pass with zero failures:

```powershell
# 1. Java Backend Full Verify + JaCoCo >= 80% Coverage Gate
cd backend
.\mvnw.cmd clean verify -B

# 2. PostgreSQL 16 Mandatory CI Integration Verify (requires live PostgreSQL)
.\mvnw.cmd test -Dsurefire.excludedGroups=none -Dtest=PostgresCiIntegrationTest

# 3. Python AI Service Tests & Linting
cd ..\ai-service
ruff check app tests
python -m pytest tests -v --tb=short

# 4. Frontend Lint, Unit Tests & Production Build
cd ..\frontend
npm run lint
npm test
npm run build
```

---

## 4. Database Migrations (Flyway)

- Database schema changes must be added as sequential Flyway migration scripts in `backend/src/main/resources/db/migration/V{version}__{description}.sql`.
- Do not edit previously merged migration files.
- Always include `IF NOT EXISTS` guards where supported and verify foreign key index coverage.
