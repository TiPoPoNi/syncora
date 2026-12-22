import json
import logging
import os
from datetime import datetime, timezone
from typing import Optional

import joblib
import numpy as np

from ..config import settings
from .feature_extractor import extract_contributing_factors, extract_features
from .model_pipeline import (
    MODEL_DIR,
    generate_benchmark_fixtures,
    prepare_training_arrays,
    temporal_train_test_split,
    train_and_evaluate_pipeline,
)
from .schemas import (
    PipelineEvaluationMetrics,
    TaskDelayRiskPrediction,
    TaskFeaturesInput,
    TrainPipelineRequest,
)

logger = logging.getLogger("syncora.ai.ml")


class MLService:
    def __init__(self):
        self.model_path = os.path.join(MODEL_DIR, "task_delay_risk_v1.joblib")
        self.duration_model_path = os.path.join(MODEL_DIR, "task_duration_reg_v1.joblib")
        self.meta_path = os.path.join(MODEL_DIR, "metadata.json")
        self.model = None
        self.duration_model = None
        self.metadata = None
        self.min_real_samples_threshold = max(1, settings.ml_min_training_samples)
        self.default_real_samples = 5
        self.monitoring_counters = {
            "total_predictions_served": 0,
            "ready_predictions_served": 0,
            "suppressed_not_ready_count": 0,
            "high_risk_flagged_count": 0,
            "last_trained_at": None,
            "retrain_runs": 0,
        }

    def preload(self):
        if self.model is not None and self.metadata is not None:
            return
        if os.path.exists(self.model_path):
            try:
                self.model = joblib.load(self.model_path)
            except Exception as exc:
                logger.warning("Failed to load ML classifier artifact: %s", exc)
                self.model = None
        if os.path.exists(self.duration_model_path):
            try:
                self.duration_model = joblib.load(self.duration_model_path)
            except Exception as exc:
                logger.warning("Failed to load ML duration regressor artifact: %s", exc)
                self.duration_model = None
        if os.path.exists(self.meta_path):
            try:
                with open(self.meta_path, "r", encoding="utf-8") as f:
                    self.metadata = json.load(f)
            except Exception as exc:
                logger.warning("Failed to load ML metadata artifact: %s", exc)
                self.metadata = None

        if self.model is None:
            try:
                self.run_benchmark()
            except Exception as exc:
                logger.warning("Failed to initialize baseline benchmark model: %s", exc)

    def get_status(self, real_sample_count: Optional[int] = None):
        current_samples = real_sample_count if real_sample_count is not None else self.default_real_samples
        ready = current_samples >= self.min_real_samples_threshold and self.model is not None
        return {
            "model_artifact_present": os.path.exists(self.model_path) or self.model is not None,
            "current_real_samples": current_samples,
            "min_samples_required": self.min_real_samples_threshold,
            "status": "READY" if ready else "NOT_READY",
            "message": (
                f"Calibrated delay-risk model active with {current_samples} verified historical outcomes."
                if ready
                else f"Insufficient verified historical completion outcomes (currently {current_samples} < {self.min_real_samples_threshold}). Real ML risk scores remain suppressed to prevent synthetic fabrication."
            ),
            "benchmark_metrics": self.metadata,
        }

    def get_monitoring_metrics(self):
        return {
            **self.monitoring_counters,
            "min_samples_required": self.min_real_samples_threshold,
            "active_model_version": (self.metadata or {}).get("model_version", "untrained"),
            "dataset_label": (self.metadata or {}).get("dataset_label", "synthetic_benchmark"),
            "latest_evaluation": self.metadata,
        }

    def predict_delay_risk(
        self,
        task: TaskFeaturesInput,
        real_sample_count: Optional[int] = None,
    ) -> TaskDelayRiskPrediction:
        self.preload()
        now_iso = datetime.now(timezone.utc).isoformat()
        current_samples = real_sample_count if real_sample_count is not None else self.default_real_samples
        factors = extract_contributing_factors(task, 0.0)
        self.monitoring_counters["total_predictions_served"] += 1

        if current_samples < self.min_real_samples_threshold or self.model is None:
            self.monitoring_counters["suppressed_not_ready_count"] += 1
            return TaskDelayRiskPrediction(
                target="TASK_DELAY_RISK",
                task_id=task.task_id,
                task_name=task.task_name,
                project_id=task.project_id,
                status="NOT_READY",
                delay_risk_score=None,
                predicted_duration_days=None,
                predicted_schedule_deviation_days=None,
                resource_overload_risk=None,
                project_completion_risk=None,
                risk_level="UNASSESSED",
                model_version="v1.0-pending-data",
                contributing_factors=factors,
                limitations=f"ML inference suppressed: Requires >= {self.min_real_samples_threshold} verified completed historical tasks (current pool: {current_samples}). Displaying deterministic schedule risk factors.",
                prediction_timestamp=now_iso,
            )

        features = extract_features(task).reshape(1, -1)
        if hasattr(self.model, "predict_proba") and len(getattr(self.model, "classes_", [0, 1])) >= 2:
            prob = float(self.model.predict_proba(features)[0][1])
        else:
            prob = float(self.model.predict(features)[0])
        rounded_prob = round(max(0.0, min(1.0, prob)), 4)

        predicted_dur = float(task.estimated_duration)
        if self.duration_model is not None:
            predicted_dur = round(max(0.0, float(self.duration_model.predict(features)[0])), 2)
        deviation = round(predicted_dur - float(task.estimated_duration), 2)

        overload_risk = round(
            min(1.0, max(0.0, (0.5 if task.has_resource_conflict else 0.0) + min(0.5, task.worker_active_workload * 0.12))),
            4,
        )
        project_risk = round(
            min(1.0, max(rounded_prob, 0.75 * rounded_prob + (0.25 if task.is_critical else 0.0))),
            4,
        )

        risk_level = "HIGH" if rounded_prob >= 0.7 else ("MEDIUM" if rounded_prob >= 0.4 else "LOW")
        self.monitoring_counters["ready_predictions_served"] += 1
        if risk_level == "HIGH":
            self.monitoring_counters["high_risk_flagged_count"] += 1

        return TaskDelayRiskPrediction(
            target="TASK_DELAY_RISK",
            task_id=task.task_id,
            task_name=task.task_name,
            project_id=task.project_id,
            status="EVALUATED",
            delay_risk_score=rounded_prob,
            predicted_duration_days=predicted_dur,
            predicted_schedule_deviation_days=deviation,
            resource_overload_risk=overload_risk,
            project_completion_risk=project_risk,
            risk_level=risk_level,
            model_version=(self.metadata or {}).get("model_version", "v1.1-historical"),
            contributing_factors=factors,
            limitations="Advisory delay, duration, and overload estimates trained on chronological task history; deterministic CPM engine remains authoritative.",
            prediction_timestamp=now_iso,
        )

    def train_from_records(self, req: TrainPipelineRequest, is_retrain: bool = False) -> PipelineEvaluationMetrics:
        os.makedirs(MODEL_DIR, exist_ok=True)
        threshold = req.min_samples_override if req.min_samples_override is not None else self.min_real_samples_threshold
        X, y, y_dur, timestamps = prepare_training_arrays(req.samples)
        X_train, y_train, X_test, y_test, y_dur_train, y_dur_test = temporal_train_test_split(
            X, y, timestamps, test_ratio=0.25, y_duration=y_dur
        )

        ts_tag = datetime.now(timezone.utc).strftime("%Y%m%d%H%M%S")
        version = f"v1.{'2' if is_retrain else '1'}-{req.model_type}-{ts_tag}"

        pipeline, metrics, duration_regressor = train_and_evaluate_pipeline(
            X_train,
            y_train,
            X_test,
            y_test,
            model_type=req.model_type,
            model_version=version,
            y_dur_train=y_dur_train,
            y_dur_test=y_dur_test,
            dataset_label=req.dataset_label,
            min_ready_samples=threshold,
        )

        joblib.dump(pipeline, self.model_path)
        self.model = pipeline
        if duration_regressor is not None:
            joblib.dump(duration_regressor, self.duration_model_path)
            self.duration_model = duration_regressor

        self.metadata = metrics.model_dump()
        with open(self.meta_path, "w", encoding="utf-8") as f:
            json.dump(self.metadata, f, indent=2)

        self.monitoring_counters["last_trained_at"] = datetime.now(timezone.utc).isoformat()
        if is_retrain:
            self.monitoring_counters["retrain_runs"] += 1

        return metrics

    def run_benchmark(self) -> PipelineEvaluationMetrics:
        os.makedirs(MODEL_DIR, exist_ok=True)
        X, y, timestamps = generate_benchmark_fixtures(n_samples=200, random_seed=42)
        y_dur = np.maximum(1.0, X[:, 0] + y * 2.5).astype(np.float32)
        X_train, y_train, X_test, y_test, y_dur_train, y_dur_test = temporal_train_test_split(
            X, y, timestamps, test_ratio=0.25, y_duration=y_dur
        )

        pipeline, metrics, duration_regressor = train_and_evaluate_pipeline(
            X_train,
            y_train,
            X_test,
            y_test,
            model_type="logistic_regression",
            model_version="v1.0-synthetic-benchmark",
            y_dur_train=y_dur_train,
            y_dur_test=y_dur_test,
            dataset_label="synthetic_benchmark",
            min_ready_samples=self.min_real_samples_threshold,
        )

        joblib.dump(pipeline, self.model_path)
        self.model = pipeline
        if duration_regressor is not None:
            joblib.dump(duration_regressor, self.duration_model_path)
            self.duration_model = duration_regressor

        self.metadata = metrics.model_dump()
        with open(self.meta_path, "w", encoding="utf-8") as f:
            json.dump(self.metadata, f, indent=2)

        return metrics


ml_service = MLService()
