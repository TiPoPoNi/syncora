import pytest
from fastapi.testclient import TestClient

from app.config import settings
from app.main import app
from app.providers.openai_provider import OpenAIProvider
from app.schemas.assistant import AssistantChatRequest, ProjectContext, TaskContext

client = TestClient(app)


def _sample_chat_payload(message: str = "What tasks have zero slack?"):
    return {
        "projectContext": {
            "projectId": 10,
            "projectName": "AI Resilience Project",
            "deadlineStatus": "AT_RISK",
            "minimumProjectDurationDays": 8,
            "criticalPathSequence": ["Requirements", "Build"],
            "tasks": [
                {
                    "id": 1,
                    "name": "Requirements",
                    "durationDays": 3,
                    "isCritical": True,
                    "totalSlack": 0,
                }
            ],
            "reportedDelays": [],
            "resourceConflicts": [],
            "activeRecommendations": [],
        },
        "userMessage": message,
        "conversationHistory": [],
    }


def test_oversized_chat_message_rejected():
    payload = _sample_chat_payload("A" * (settings.max_message_length + 50))
    response = client.post("/api/assistant/chat", json=payload)
    assert response.status_code == 400
    assert "exceeds maximum allowed length" in response.json()["detail"]


def test_internal_token_enforcement_when_configured(monkeypatch):
    monkeypatch.setattr(settings, "internal_token", "prod-shared-secret-token")

    # Health & ready remain open for infrastructure probes
    assert client.get("/health").status_code == 200
    assert client.get("/ready").status_code == 200

    # Protected AI & ML routes reject missing or incorrect token
    assert client.post("/api/assistant/chat", json=_sample_chat_payload()).status_code == 401
    assert client.get("/ml/status", headers={"X-AI-Internal-Token": "wrong"}).status_code == 401

    # Valid internal token succeeds
    ok_ml = client.get("/ml/status", headers={"X-AI-Internal-Token": "prod-shared-secret-token"})
    assert ok_ml.status_code == 200


def test_ml_predict_delay_risk_evaluated_when_real_samples_meet_threshold():
    features = {
        "task_id": 77,
        "task_name": "Core Engine Integration",
        "project_id": 10,
        "estimated_duration": 8,
        "progress": 20,
        "priority": "HIGH",
        "is_critical": True,
        "slack_working_days": 0,
        "predecessor_count": 2,
        "successor_count": 2,
        "has_resource_conflict": True,
        "worker_active_workload": 4,
        "reported_delays_count": 1,
        "vendor_involved": True,
    }
    response = client.post("/ml/predict-delay-risk?real_sample_count=125", json=features)
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "EVALUATED"
    assert 0.0 <= data["delay_risk_score"] <= 1.0
    assert data["risk_level"] in ("LOW", "MEDIUM", "HIGH")
    assert len(data["contributing_factors"]) > 0


@pytest.mark.anyio
async def test_openai_provider_falls_back_gracefully_on_network_error(monkeypatch):
    class FailingAsyncClient:
        def __init__(self, *args, **kwargs):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc, tb):
            return False

        async def post(self, *args, **kwargs):
            raise RuntimeError("Simulated upstream timeout")

    monkeypatch.setattr("app.providers.openai_provider.httpx.AsyncClient", FailingAsyncClient)
    provider = OpenAIProvider(api_key="sk-test-key", model="gpt-4o-mini")
    req = AssistantChatRequest(
        projectContext=ProjectContext(
            projectId=1,
            projectName="Cloud Launch",
            deadlineStatus="ON_TRACK",
            criticalPathSequence=["Design"],
            tasks=[TaskContext(id=1, name="Design", isCritical=True, totalSlack=0)],
        ),
        userMessage="Why is this task critical?",
    )
    res = await provider.generate_chat_response(req)
    assert res.status == "FALLBACK_LOCAL"
    assert "Design" in res.answer or "Cloud Launch" in res.answer
