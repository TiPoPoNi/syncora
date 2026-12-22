import json
import logging

import httpx

from ..config import settings
from ..schemas.assistant import AssistantChatRequest, AssistantChatResponse
from ..schemas.scenario import ScenarioExplanationRequest, ScenarioExplanationResponse
from .base import BaseLLMProvider
from .mock_provider import MockLLMProvider

logger = logging.getLogger("syncora.ai.openai")


class OpenAIProvider(BaseLLMProvider):
    """
    Production-hardened OpenAI adapter with strict timeouts, grounded read-only
    advisory guardrails, and automatic deterministic fallback on upstream errors.
    """

    def __init__(self, api_key: str, model: str = "gpt-4o-mini"):
        self.api_key = api_key
        self.model = model
        self.fallback_provider = MockLLMProvider()

    async def generate_chat_response(self, request: AssistantChatRequest) -> AssistantChatResponse:
        if not self.api_key:
            return await self.fallback_provider.generate_chat_response(request)

        system_prompt = (
            "You are SYNCORA AI, an engineering project analytics assistant. "
            "Use strictly ONLY facts present in the supplied ProjectContext JSON. "
            "Never fabricate task IDs, dates, or resources. "
            "Remember that your advice is strictly read-only: you cannot approve budgets, bypass RBAC, or override schedules."
        )
        user_payload = json.dumps(
            {
                "question": request.userMessage,
                "projectContext": request.projectContext.model_dump(),
            },
            default=str,
        )

        try:
            async with httpx.AsyncClient(timeout=settings.request_timeout_seconds) as client:
                response = await client.post(
                    "https://api.openai.com/v1/chat/completions",
                    headers={"Authorization": f"Bearer {self.api_key}"},
                    json={
                        "model": self.model,
                        "messages": [
                            {"role": "system", "content": system_prompt},
                            {"role": "user", "content": user_payload},
                        ],
                        "temperature": 0.2,
                    },
                )
                response.raise_for_status()
                content = response.json()["choices"][0]["message"]["content"]
                return AssistantChatResponse(
                    answer=content,
                    citations=[f"OpenAI ({self.model}) + Verified ProjectContext #{request.projectContext.projectId}"],
                    relevantTaskIds=[],
                    hypothetical=False,
                    dataSnapshotVersion=request.projectContext.snapshotTimestamp,
                    status="SUCCESS",
                )
        except Exception as exc:
            logger.warning("OpenAI chat failed (%s); falling back to deterministic reasoning provider.", exc)
            fallback = await self.fallback_provider.generate_chat_response(request)
            fallback.status = "FALLBACK_LOCAL"
            return fallback

    async def generate_scenario_explanation(self, request: ScenarioExplanationRequest) -> ScenarioExplanationResponse:
        if not self.api_key:
            return await self.fallback_provider.generate_scenario_explanation(request)

        system_prompt = (
            "You are SYNCORA AI explaining a deterministic What-If schedule simulation. "
            "Cite exact dates and working day shifts from simulationResult. Do not alter numbers."
        )
        payload = json.dumps(
            {
                "scenario": request.scenarioParameters.model_dump(),
                "simulationResult": request.simulationResult.model_dump(),
            },
            default=str,
        )

        try:
            async with httpx.AsyncClient(timeout=settings.request_timeout_seconds) as client:
                response = await client.post(
                    "https://api.openai.com/v1/chat/completions",
                    headers={"Authorization": f"Bearer {self.api_key}"},
                    json={
                        "model": self.model,
                        "messages": [
                            {"role": "system", "content": system_prompt},
                            {"role": "user", "content": payload},
                        ],
                        "temperature": 0.2,
                    },
                )
                response.raise_for_status()
                content = response.json()["choices"][0]["message"]["content"]
                return ScenarioExplanationResponse(
                    explanation=content,
                    impactSummary=f"Forecast shifts {request.simulationResult.originalForecast} -> {request.simulationResult.simulatedForecast}",
                    risksAndAssumptions=[
                        "Simulation is strictly hypothetical and advisory; active database records were not modified.",
                    ],
                    recommendedNextStep="Review impact with authorized Project Manager before committing schedule changes.",
                    citations=[f"OpenAI ({self.model}) + Java SchedulingEngine"],
                    status="SUCCESS",
                )
        except Exception as exc:
            logger.warning("OpenAI scenario explanation failed (%s); using deterministic explanation.", exc)
            return await self.fallback_provider.generate_scenario_explanation(request)


def get_llm_provider() -> BaseLLMProvider:
    if settings.llm_provider.lower() == "openai" and settings.openai_api_key:
        return OpenAIProvider(api_key=settings.openai_api_key, model=settings.openai_model)
    return MockLLMProvider()

