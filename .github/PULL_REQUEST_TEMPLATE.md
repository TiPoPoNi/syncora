## Summary
<!-- Summarize the changes and link any related issue -->

## Type of Change
- [ ] Bug fix (non-breaking change addressing an issue)
- [ ] Feature (new capability or integration)
- [ ] Security / Multi-tenancy hardening
- [ ] Performance / Database optimization
- [ ] Documentation / UI polish

## Verification Checklist
- [ ] Backend tests & JaCoCo >= 80% coverage pass (`mvn clean verify -f backend/pom.xml`)
- [ ] Frontend TypeScript, ESLint, Vitest & Vite build pass (`npm run lint && npm test && npm run build`)
- [ ] Python AI service tests & Ruff pass (`pytest tests && ruff check app tests`)
- [ ] Updated relevant docs/changelog if behavior changed
- [ ] Confirmed no secrets, `.env` files, or generated runtime artifacts are committed
