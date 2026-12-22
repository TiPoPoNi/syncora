from typing import Optional

from fastapi import APIRouter, HTTPException, Query

from ..ml.ml_service import ml_service
from ..ml.schemas import (
    PipelineEvaluationMetrics,
    TaskDelayRiskPrediction,
    TaskFeaturesInput,
    TrainPipelineRequest,
)

router = APIRouter(prefix="/ml", tags=["Machine Learning"])


@router.get("/status")
async def get_ml_status(
    real_sample_count: Optional[int] = Query(default=None, ge=0, description="Observed completed tasks count from primary DB")
):
    """Returns data readiness and operational status of the ML delay-risk prediction service."""
    return ml_service.get_status(real_sample_count=real_sample_count)


@router.get("/metrics")
async def get_ml_monitoring_metrics():
    """Returns model version metadata, training metrics, and prediction serving telemetry."""
    ml_service.preload()
    return ml_service.get_monitoring_metrics()


@router.post("/train", response_model=PipelineEvaluationMetrics)
async def train_ml_pipeline(request: TrainPipelineRequest):
    """Trains the ML delay-risk and duration models from chronologically ordered task outcome samples."""
    try:
        return ml_service.train_from_records(request, is_retrain=False)
    except ValueError as err:
        raise HTTPException(status_code=400, detail=str(err)) from err


@router.post("/retrain", response_model=PipelineEvaluationMetrics)
async def retrain_ml_pipeline(request: TrainPipelineRequest):
    """Retrains and re-registers the ML delay-risk and duration models from refreshed task outcomes."""
    try:
        return ml_service.train_from_records(request, is_retrain=True)
    except ValueError as err:
        raise HTTPException(status_code=400, detail=str(err)) from err


@router.post("/predict-delay-risk", response_model=TaskDelayRiskPrediction)
async def predict_task_delay_risk(
    task: TaskFeaturesInput,
    real_sample_count: Optional[int] = Query(default=None, ge=0),
):
    """
    Evaluates delay risk and expected duration for a task based on validated feature inputs.
    Enforces the readiness threshold before emitting calibrated probabilities.
    """
    return ml_service.predict_delay_risk(task, real_sample_count=real_sample_count)


@router.post("/evaluate-pipeline", response_model=PipelineEvaluationMetrics)
async def evaluate_pipeline():
    """Runs reproducible evaluation on documented synthetic benchmark fixtures."""
    return ml_service.run_benchmark()
