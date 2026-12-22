# Production Deployment & Hosting Guide (Syncora)

See the canonical production deployment runbook in [`../DEPLOYMENT.md`](../DEPLOYMENT.md) covering:

- Free/low-cost hosting platform limits (GitHub Pages, Render `render.yaml`, Neon PostgreSQL 16, Railway)
- Production multi-stage Docker & Compose launch (`docker-compose.prod.yml`)
- HTTPS, environment variables (`.env.example`), Flyway PostgreSQL migrations, rollback, and Actuator health checks
