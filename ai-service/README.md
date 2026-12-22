# Syncora AI & Machine Learning Microservice

## Overview

The Python FastAPI `ai-service` provides two tightly scoped analytical capabilities to the Spring Boot core:

1. **Deterministic Project Context Assistant & Scenario Explainer (`/api/assistant/*`)**
   - Answers natural-language project questions strictly grounded in the Spring Boot `ProjectContext` snapshot (critical path tasks, slack, conflicts, reported delays, recommendations).
   - Explains hypothetical What-If schedule simulation diffs calculated authoritatively by the Java `SchedulingEngine`.
   - Optionally calls OpenAI Chat Completions (`LLM_PROVIDER=openai`) with strict timeouts (`AI_REQUEST_TIMEOUT_SECONDS`) and automatically falls back to deterministic context reasoning on upstream timeouts or API failures.
2. **Task Delay-Risk ML Pipeline (`/ml/*`)**
   - Uses a `StandardScaler` + `LogisticRegression` (with `DecisionTreeClassifier` option) Scikit-Learn pipeline trained over chronological (`temporal_train_test_split`) 12-feature vectors (duration, remaining duration, progress, priority, critical path flag, slack working days, predecessor/successor counts, active conflicts, worker load, reported delays, vendor involvement).
   - Enforces a **100-sample governance gate**: real probability scores (`EVALUATED`) are emitted only once verified completed historical outcomes reach `>= 100`; below that threshold, the service honestly returns `NOT_READY` (`delay_risk_score: null`, `UNASSESSED`) plus deterministic risk factors instead of extrapolating synthetic predictions.

## Security & Authorization Boundaries

- The AI service never queries PostgreSQL directly and cannot bypass Spring Boot RBAC or multi-tenant isolation; it receives pre-authorized context snapshots from `AiAssistantService`.
- In production, setting `AI_INTERNAL_TOKEN` requires all `/api/*` and `/ml/*` calls to present a matching `X-AI-Internal-Token` header checked with constant-time comparison (`hmac.compare_digest`).
- AI answers and scenario simulations are strictly read-only advisories; schedule mutations always go through RBAC-enforced Java endpoints.

## Running Locally & Testing

```bash
cd ai-service
python -m pytest tests -v --tb=short
uvicorn app.main:app --host 0.0.0.0 --port 8000
```
