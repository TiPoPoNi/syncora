import os
from typing import List

from pydantic import BaseModel


def _parse_origins(raw: str) -> List[str]:
    origins = [item.strip() for item in raw.split(",") if item.strip()]
    return origins or ["http://localhost:8080", "http://127.0.0.1:8080"]


class Settings(BaseModel):
    app_name: str = "SYNCORA Intelligent Project AI Service"
    app_version: str = os.getenv("AI_SERVICE_VERSION", "1.1.0")
    llm_provider: str = os.getenv("LLM_PROVIDER", "mock")  # "mock" (deterministic grounded) or "openai"
    openai_api_key: str = os.getenv("OPENAI_API_KEY", "")
    openai_model: str = os.getenv("OPENAI_MODEL", "gpt-4o-mini")
    request_timeout_seconds: float = float(os.getenv("AI_REQUEST_TIMEOUT_SECONDS", "15.0"))
    max_message_length: int = int(os.getenv("AI_MAX_MESSAGE_LENGTH", "2000"))
    internal_token: str = os.getenv("AI_INTERNAL_TOKEN", "")
    ml_min_training_samples: int = int(os.getenv("ML_MIN_TRAINING_SAMPLES", "100"))
    allowed_origins: List[str] = _parse_origins(
        os.getenv("ALLOWED_ORIGINS", "http://localhost:8080,http://127.0.0.1:8080")
    )
    environment: str = os.getenv("ENVIRONMENT", "development")


settings = Settings()
