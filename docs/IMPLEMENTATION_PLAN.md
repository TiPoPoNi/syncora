# SYNCORA — Engineering Upgrade Implementation Plan

**Branch**: `feature/syncora-engineering-upgrade`  
**Target Remote**: `https://github.com/TiPoPoNi/syncora.git`  
**Live Static Demo**: `https://tipoponi.github.io/syncora/`

## Execution Phases & Completion Status

1. **Phase 01 — Security & Multi-Tenancy (`COMPLETE — VERIFIED`)**
   - `TenantAuthorizationHelper` fail-closed multi-tenant enforcement across services, controllers, and API keys.
   - Global `LOWER(username)` uniqueness, SHA-256 single-use invitation/reset tokens, refresh rotation + replay revocation, brute-force lockouts, and `ProdSecurityValidator`.
2. **Phase 02 — Core Scheduling Engine (`COMPLETE — VERIFIED`)**
   - Verified `FS`/`SS`/`FF`/`SF` precedence, Kahn's cycle detection, critical paths, float, delay propagation, stable task-ID conflicts, optimizer persistence fixes, `PESSIMISTIC_WRITE` locks, and configurable `WorkingDayCalculator`.
3. **Phase 03 — Financial & Preference Integrity (`COMPLETE — VERIFIED`)**
   - `BigDecimal` calculations, single currency validation, PO over-delivery and duplicate guards, and consolidated `user_preferences` schema (`V17`).
4. **Phase 04 — Integrations (`COMPLETE — VERIFIED`)**
   - Spring Mail SMTP delivery, Google Calendar & Microsoft Outlook OAuth sync/refresh/revocation, `.ics` export, signed webhooks, and scoped API keys.
5. **Phase 05 — Machine Learning Pipeline (`COMPLETE — VERIFIED`)**
   - `TaskOutcomeRecord` -> time-ordered Scikit-Learn training & scoring -> MAE/RMSE/F1 evaluation -> configurable `>= 100`-record gate & heuristic fallback.
6. **Phase 06 — Database & Performance (`COMPLETE — VERIFIED`)**
   - Flyway `V1`–`V17` verified on real `postgres:16-alpine` (both `PostgresCiIntegrationTest` and `PostgresTestcontainersIntegrationTest`), `Pageable` endpoints, indexing, and benchmark suite (`100`–`5,000` tasks).
7. **Phase 07–08 — Responsive UI/UX & Environment Separation (`COMPLETE — VERIFIED`)**
   - Interactive Gantt chart, mobile Chrome responsiveness across 7 viewports (`<= 4px` overflow), Nexora Technologies (`NEX`) synthetic seed data, and strict `VITE_DEMO_MODE` isolation.
8. **Phase 09–12 — Docker, CI/CD, Testing & Cleanup (`COMPLETE — VERIFIED`)**
   - Production multi-stage non-root containers, internal network isolation, Maven Wrapper (`mvnw` / `mvnw.cmd`), `206` backend tests (`83.42%` JaCoCo line coverage), `17` Pytest tests, `8` Vitest tests, `2` Docker-backed Playwright E2E tests, untracked 224 test PDFs.
9. **Phase 13–17 — Screenshots, Documentation & Git Publication (`COMPLETE LOCALLY — PENDING GIT PUSH VERIFICATION`)**
   - Captured 28 fresh desktop/mobile screenshots + preview/banner assets (`docs/screenshots/`, `docs/assets/`), updated technical docs + `README.md`, staged logical commits for GitHub publication.
