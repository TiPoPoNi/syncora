# Syncora — AI Assistant & Machine Learning Delay Prediction Architecture

Syncora separates **deterministic project scheduling metrics** (computed strictly inside Java) from **bounded AI assistance and ML statistical risk scoring** (isolated inside the Python FastAPI microservice `ai-service/`).

---

## 1. Service Isolation & Security Boundary

- **No Direct Database Access**: `ai-service/` holds zero JDBC or PostgreSQL credentials. Spring Boot resolves organization tenancy (`TenantAuthorizationHelper`) and RBAC permissions (`@PreAuthorize`), prepares sanitized context, and invokes `ai-service` via `AiServiceClient`.
- **Internal Token Protection**: When `AI_INTERNAL_TOKEN` is configured, FastAPI validates the `X-AI-Internal-Token` header on sensitive inference/training routes.
- **Prompt Safeguards**: `AiAssistantService` sanitizes user inputs, bounds payload length, and strips control patterns before constructing grounded context prompts.
- **Resilience & Graceful Fallback**: `AiServiceClient` applies bounded connect/read timeouts and exponential-backoff retries (`AI_SERVICE_TIMEOUT_MS`, `AI_SERVICE_MAX_RETRIES`). If `ai-service` or external LLM APIs are unavailable, Syncora falls back cleanly to deterministic rule-based insights without blocking project workflows.

---

## 2. End-to-End Machine Learning Pipeline (`ai-service/app/ml/`)

### Stage Flow
1. **Outcome Ingestion (`TaskOutcomeRecord`)**: Spring Boot records historical task planned vs. actual dates, variance days, dependencies, resource load, and delay flags inside `task_outcome_records`.
2. **Preprocessing & Feature Engineering**:
   - Missing numeric values handled with `SimpleImputer(strategy="median")` (`scikit-learn` `Pipeline`).
   - Features include planned duration, dependency counts, critical path flag (`is_critical`), worker active task load, resource allocation percentage, and priority encoding.
   - Chronological / time-aware train-test split prevents data leakage from future outcomes.
3. **Training & Baseline Comparison (`/ml/train`, `/ml/retrain`)**:
   - Compares candidate models (`RandomForestClassifier` / `LogisticRegression`) against a majority/stratified `DummyClassifier` baseline alongside a duration regression model (`MAE`, `RMSE`).
   - Governance Gate (`ML_MIN_TRAINING_SAMPLES`, default `100`): ML predictions remain gated behind explicit sufficiency & quality validation checks until enough valid representative records exist; otherwise Syncora reports heuristic risk scores with clear fallback indicators.
4. **Monitoring & Inference (`/ml/predict-delay-risk`, `/ml/metrics`)**:
   - Returns structured risk outputs: `delay_risk_score`, `predicted_duration_days`, `predicted_schedule_deviation_days`, `resource_overload_risk`, and `project_completion_risk`.
   - `/ml/metrics` exposes model version, activation threshold, sample counts, and inference request telemetry (`HistoricalAnalyticsController` -> `/api/analytics/ml/*`).

---

## 3. Capabilities & Known Limitations

- **Capabilities**: Delay probability ranking across project tasks, duration slip estimation, resource overload flagging, schedule deviation warnings, grounded Q&A explanations, and what-if delay simulation commentary.
- **Limitations**: Predictive accuracy in newly onboarded organizations relies on synthetic/heuristic baselines until at least 100 validated historical `TaskOutcomeRecord` samples accumulate; AI chat commentary never mutates tasks or budgets autonomously.
