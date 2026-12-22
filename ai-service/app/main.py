import hmac
import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse

from .api.ml_routes import router as ml_router
from .api.routes import router as assistant_router
from .config import settings
from .ml.ml_service import ml_service

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s %(levelname)s [%(name)s] %(message)s",
)
logger = logging.getLogger("syncora.ai")


@asynccontextmanager
async def lifespan(_: FastAPI):
    logger.info("Initializing SYNCORA AI Service (provider=%s, env=%s)", settings.llm_provider, settings.environment)
    ml_service.preload()
    yield
    logger.info("Shutting down SYNCORA AI Service cleanly")


app = FastAPI(
    title=settings.app_name,
    version=settings.app_version,
    description="Deterministic Project-Context Reasoning, What-If Scenario Explanation, and Delay-Risk ML Microservice",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.allowed_origins,
    allow_credentials=False,
    allow_methods=["GET", "POST", "OPTIONS"],
    allow_headers=["Content-Type", "X-AI-Internal-Token"],
)


@app.middleware("http")
async def internal_service_auth_and_error_boundary(request: Request, call_next):
    path = request.url.path
    # Enforce shared internal token on protected AI/ML routes when configured in production
    expected_token = settings.internal_token.strip()
    if expected_token and (path.startswith("/api/") or path.startswith("/ml/")):
        supplied = request.headers.get("X-AI-Internal-Token", "")
        if not hmac.compare_digest(supplied, expected_token):
            return JSONResponse(
                status_code=401,
                content={"detail": "Unauthorized: missing or invalid internal AI service token."},
            )
    try:
        return await call_next(request)
    except Exception:
        logger.exception("Unhandled exception while serving %s %s", request.method, path)
        return JSONResponse(
            status_code=500,
            content={"detail": "Internal AI service error. Check server logs."},
        )


app.include_router(assistant_router)
app.include_router(ml_router)


@app.get("/health", tags=["System"])
def health_check():
    ml_status = ml_service.get_status()
    return {
        "status": "healthy",
        "service": "ai-service",
        "version": settings.app_version,
        "provider": settings.llm_provider,
        "ml_model_loaded": ml_status.get("model_artifact_present", False),
    }


@app.get("/ready", tags=["System"])
def readiness_check():
    ml_status = ml_service.get_status()
    return {
        "ready": True,
        "provider": settings.llm_provider,
        "ml_model_loaded": ml_status.get("model_artifact_present", False),
    }
