from fastapi import APIRouter, HTTPException

from ..config import settings
from ..schemas.assistant import AssistantChatRequest, AssistantChatResponse
from ..schemas.scenario import ScenarioExplanationRequest, ScenarioExplanationResponse
from ..services.assistant_service import AssistantService

router = APIRouter(prefix="/api/assistant", tags=["AI Assistant"])
assistant_service = AssistantService()


@router.post("/chat", response_model=AssistantChatResponse)
async def chat_endpoint(request: AssistantChatRequest):
    if not request.userMessage or not request.userMessage.strip():
        raise HTTPException(status_code=400, detail="User message cannot be empty")
    if len(request.userMessage) > settings.max_message_length:
        raise HTTPException(
            status_code=400,
            detail=f"User message exceeds maximum allowed length of {settings.max_message_length} characters.",
        )
    if len(request.conversationHistory) > 40:
        request.conversationHistory = request.conversationHistory[-40:]
    return await assistant_service.chat(request)


@router.post("/explain-scenario", response_model=ScenarioExplanationResponse)
async def explain_scenario_endpoint(request: ScenarioExplanationRequest):
    if not request.scenarioParameters or not request.scenarioParameters.scenarioType:
        raise HTTPException(status_code=400, detail="Scenario parameters are required")
    return await assistant_service.explain_scenario(request)
