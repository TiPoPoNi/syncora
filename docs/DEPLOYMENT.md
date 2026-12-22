# Syncora — Deployment Reference

For the complete step-by-step deployment guide, free/low-cost cloud hosting evaluation (GitHub Pages + Neon PostgreSQL 16 + Render/Railway), Docker Compose commands, backup/rollback procedures, and readiness endpoints, refer to [`../DEPLOYMENT.md`](../DEPLOYMENT.md).

---

## Environment Variable Summary Matrix

| Variable | Purpose | Required in Prod | Default / Safe Format |
| :--- | :--- | :---: | :--- |
| `SPRING_PROFILES_ACTIVE` | Active Spring profile (`prod` in containers) | Yes | `prod` |
| `SPRING_DATASOURCE_URL` | PostgreSQL 16 JDBC connection URL | Yes | `jdbc:postgresql://postgres:5432/syncora` |
| `SPRING_DATASOURCE_USERNAME` | PostgreSQL role username | Yes | `syncora` |
| `SPRING_DATASOURCE_PASSWORD` | PostgreSQL password | Yes | *(set via secret)* |
| `APP_JWT_SECRET` | Base64 HS256 JWT signing key (`>= 256 bits`) | Yes | *(set via `openssl rand -base64 48`)* |
| `APP_JWT_EXPIRATION_MS` | Access JWT lifetime (ms) | No | `900000` (15m) |
| `APP_JWT_REFRESH_EXPIRATION_MS` | Refresh token lifetime (ms) | No | `604800000` (7d) |
| `AUTH_DEV_MODE` | Enables dev shortcut flags; must be `false` in prod | Yes (`false`) | `false` |
| `SWAGGER_UI_ENABLED` | Enables OpenAPI UI; keep `false` in prod | No | `false` |
| `CORS_ALLOWED_ORIGIN` | Comma-separated allowed browser origins | Yes | `http://localhost,https://tipoponi.github.io` |
| `AI_SERVICE_URL` | Internal FastAPI URL | No | `http://ai-service:8000` |
| `AI_INTERNAL_TOKEN` | Shared internal auth secret for AI routes | Yes (Docker prod) | *(set via `openssl rand -hex 32`)* |
| `VITE_API_BASE_URL` | Build-time frontend API prefix | Build | `/api` |
| `VITE_DEMO_MODE` | Enables static browser simulation mode (`true` on Pages) | Build | `false` |
| `FRONTEND_PORT` | Host HTTP port mapped to Nginx (`8080` internal) | No | `80` |
