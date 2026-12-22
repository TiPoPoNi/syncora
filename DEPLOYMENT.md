# Syncora — Cloud & Production Deployment Guide

This guide covers containerized production deployment with Docker Compose and affordable cloud hosting options suitable for a student portfolio or production team deployment.

---

## 1. Hosting Options Evaluation (Verified Current Limits)

To keep Syncora affordable for a portfolio while running a full React + Spring Boot 3.5.6 + Python FastAPI + PostgreSQL 16 stack, we evaluated free/low-cost providers against current resource constraints:

| Component | Recommended Option | Free / Low-Cost Limits | Important Caveats |
| :--- | :--- | :--- | :--- |
| **Frontend (React/Vite)** | **GitHub Pages** (active demo) or Vercel/Cloudflare Pages | **$0/mo** auto-HTTPS CDN | Static hosting only; active GitHub Pages demo runs standalone mock fallback cleanly |
| **PostgreSQL 16 Database** | **Neon Serverless Postgres** (recommended) or Render Postgres | **Neon Free ($0/mo)**: 1 GB storage/project, scales to zero after 5m idle (wakes ~500ms), 100 CU-hrs/mo, up to 100 projects | Render Free Postgres ($0) expires & deletes **30 days after creation**; Supabase Free ($0, 500 MB) pauses after **7 days** of inactivity |
| **Spring Boot + Python AI** | **Render Web Services (`render.yaml`)** or Railway | **Render Free ($0/mo)**: 512 MB RAM, 750 hrs/mo; **Railway Trial**: $5 / 30 days, then $1/mo free micro credit (0.5 GB RAM) or $5/mo Hobby | Render Free instances spin down after **15 min** inactivity (~30–60s cold start); Java 21 JVM with 512 MB RAM should run `-XX:MaxRAMPercentage=75.0` |

> [!TIP]
> For an always-warm production portfolio without cold-start sleep or 30-day DB expiry, pair **GitHub Pages / Vercel ($0)** + **Neon Free PostgreSQL 16 ($0, perpetual)** + **Railway Hobby ($5/mo usage credit)** or two **Render Starter** containers.

---

## 2. Docker Compose Production Stack (`docker-compose.prod.yml`)

The production Compose configuration (`docker-compose.prod.yml`) orchestrates 4 isolated containers:
- **`frontend`**: Multi-stage Node 22 + unprivileged Nginx (`nginxinc/nginx-unprivileged:1.27-alpine`) serving the static SPA, security headers, cache policies, and internal `/api/*` reverse proxy. Only `frontend` binds host port `${FRONTEND_PORT:-80}:8080`.
- **`backend`**: Multi-stage Maven + Eclipse Temurin 21 JRE running as non-root `syncora`, with `SPRING_PROFILES_ACTIVE=prod` and readiness probe `/actuator/health/readiness`.
- **`ai-service`**: Multi-stage Python 3.12 runtime running as non-root `syncora` with internal-only network attachment (`syncora_internal`) and `AI_INTERNAL_TOKEN` enforcement.
- **`postgres`**: Official `postgres:16-alpine` on internal-only network (`syncora_internal`) with persistent named volume `postgres_prod_data` (`pg_isready` health check).

### Step-by-Step Launch

1. Generate a secure environment file:
   ```bash
   cp .env.example .env
   ```
   Populate required secrets (never commit `.env`):
   ```bash
   openssl rand -base64 48   # Use for APP_JWT_SECRET (>= 256 bits)
   openssl rand -hex 32     # Use for AI_INTERNAL_TOKEN & POSTGRES_PASSWORD
   ```
2. Build and start the production stack:
   ```bash
   docker compose -f docker-compose.prod.yml up -d --build
   ```
3. Verify health and readiness:
   ```bash
   docker compose -f docker-compose.prod.yml ps
   curl -fsS http://localhost/api/health
   ```

---

## 3. Cloud Deployment Using `render.yaml` & Neon PostgreSQL

1. Create a free PostgreSQL 16 database on **Neon** (`sslmode=require`) and note the JDBC connection string (`jdbc:postgresql://<neon-host>/neondb?sslmode=require`), username, and password.
2. In **Render Dashboard -> Blueprints**, connect this GitHub repository (using [`render.yaml`](render.yaml)).
3. Configure the prompted secrets cleanly in Render Environment Variables:
   - `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`
   - `APP_JWT_SECRET` (auto-generated >= 256 bits)
   - `CORS_ALLOWED_ORIGIN=https://tipoponi.github.io` (or your frontend custom domain)
   - `AI_INTERNAL_TOKEN` (shared secret auto-injected across `syncora-backend` and `syncora-ai`)
4. **HTTPS**: Render, GitHub Pages, Vercel, and Cloudflare automatically terminate TLS 1.2/1.3 certificates. Set `VITE_API_BASE_URL=https://<your-backend-host>/api` when building standalone static frontends pointing at a live backend.

---

## 4. Flyway Database Migration & Rollback Strategy

- **Production Profile Rules (`application-prod.yml`)**:
  - `spring.jpa.hibernate.ddl-auto=validate` (Hibernate never alters production tables directly).
  - `spring.flyway.enabled=true` and `validate-on-migrate=true`.
  - Migrations `V1` through `V17` execute sequentially at startup inside database transactions.
- **Pre-Deployment Backup**:
  ```bash
  pg_dump -h <host> -U <user> -d <db> -F c -f backup_$(date +%Y%m%d_%H%M%S).dump
  ```
- **Rollback Procedure**:
  1. Never edit already-applied `V1..V17` SQL files once committed.
  2. To revert an application release, re-deploy the prior GHCR image tag (`ghcr.io/<owner>/syncora-backend:<previous-sha>`) and restore the PostgreSQL pre-deploy snapshot via `pg_restore --clean --if-exists` if schema rollback is required.
  3. Re-verify `/actuator/health/readiness` and `/api/health` return HTTP `200`.

---

## 5. Health Monitoring

- **Backend Liveness**: `GET /actuator/health/liveness` (public)
- **Backend Readiness**: `GET /actuator/health/readiness` (public, checks DB connection pool & Flyway)
- **Backend Application Health**: `GET /api/health` (public)
- **Protected Runtime Metrics**: `GET /actuator/metrics` (requires `ADMIN` / `ORGANIZATION_ADMIN` / `ORGANIZATION_OWNER` JWT)
- **AI Service Liveness / Readiness**: `GET /health` & `GET /ready` (internal Docker network)
