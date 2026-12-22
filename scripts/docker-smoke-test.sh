#!/usr/bin/env bash
set -euo pipefail

COMPOSE_FILE="${1:-docker-compose.prod.yml}"
PROJECT_NAME="${COMPOSE_PROJECT_NAME:-syncora-smoke}"

cleanup() {
  echo "[smoke] Tearing down stack ($PROJECT_NAME)..."
  docker compose -p "$PROJECT_NAME" -f "$COMPOSE_FILE" down -v --remove-orphans || true
}
trap cleanup EXIT

export POSTGRES_PASSWORD="${POSTGRES_PASSWORD:-syncora_smoke_pg_pass_2026}"
export APP_JWT_SECRET="${APP_JWT_SECRET:-U3Ryb25nU21va2VUZXN0SldUS2V5MzJCeXRlc0ZvclN5bmNvcmEyMDI2}"
export AI_INTERNAL_TOKEN="${AI_INTERNAL_TOKEN:-syncora_smoke_ai_internal_token_2026}"

echo "[smoke] Validating compose configuration..."
docker compose -f "$COMPOSE_FILE" config -q

echo "[smoke] Building images and starting stack..."
docker compose -p "$PROJECT_NAME" -f "$COMPOSE_FILE" up -d --build

echo "[smoke] Waiting for backend readiness & AI health (max 150s)..."
for i in $(seq 1 50); do
  if docker compose -p "$PROJECT_NAME" -f "$COMPOSE_FILE" exec -T backend curl -fsS http://127.0.0.1:8080/actuator/health/readiness >/dev/null 2>&1 \
     && docker compose -p "$PROJECT_NAME" -f "$COMPOSE_FILE" exec -T ai-service python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=2)" >/dev/null 2>&1; then
    echo "[smoke] Backend and AI service are ready!"
    break
  fi
  if [ "$i" -eq 50 ]; then
    echo "[smoke] Timed out waiting for services!"
    docker compose -p "$PROJECT_NAME" -f "$COMPOSE_FILE" logs --tail=80
    exit 1
  fi
  sleep 3
done

echo "[smoke] Checking non-root execution..."
test "$(docker compose -p "$PROJECT_NAME" -f "$COMPOSE_FILE" exec -T backend id -u)" != "0"
test "$(docker compose -p "$PROJECT_NAME" -f "$COMPOSE_FILE" exec -T ai-service id -u)" != "0"
test "$(docker compose -p "$PROJECT_NAME" -f "$COMPOSE_FILE" exec -T frontend id -u)" != "0"

echo "[smoke] Checking Nginx frontend, SPA fallback, and /api reverse proxy..."
FRONTEND_PORT="${FRONTEND_PORT:-80}"
curl -fsS "http://127.0.0.1:${FRONTEND_PORT}/healthz" | grep -q "OK"
curl -fsS "http://127.0.0.1:${FRONTEND_PORT}/projects" | grep -qi "SYNCORA"
curl -fsS "http://127.0.0.1:${FRONTEND_PORT}/api/health" | grep -qi "UP\|OK\|healthy"

echo "[smoke] All Docker runtime smoke checks PASSED."
