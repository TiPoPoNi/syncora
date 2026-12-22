import os
import pytest
from datetime import datetime
from fastapi.testclient import TestClient
from app.main import app
from app.ml.ml_service import ml_service
from app.ml.schemas import TaskFeaturesInput
from app.ml.feature_extractor import extract_features, FEATURE_NAMES
from app.ml.model_pipeline import (
    generate_benchmark_fixtures,
    temporal_train_test_split,
    train_and_evaluate_pipeline
)

client = TestClient(app)


@pytest.fixture(autouse=True)
def isolated_ml_artifacts(tmp_path, monkeypatch):
    """Keep pytest training/benchmark outputs out of checked-in model files."""
    monkeypatch.setattr(ml_service, "model_path", os.path.join(str(tmp_path), "task_delay_risk_v1.joblib"))
    monkeypatch.setattr(ml_service, "duration_model_path", os.path.join(str(tmp_path), "task_duration_reg_v1.joblib"))
    monkeypatch.setattr(ml_service, "meta_path", os.path.join(str(tmp_path), "metadata.json"))
    monkeypatch.setattr(ml_service, "model", None)
    monkeypatch.setattr(ml_service, "duration_model", None)
    monkeypatch.setattr(ml_service, "metadata", None)
    monkeypatch.setattr(ml_service, "monitoring_counters", dict(ml_service.monitoring_counters))
    yield

def test_feature_extraction_no_data_leakage():
    task = TaskFeaturesInput(
        task_id=10,
        task_name="Backend API",
        project_id=1,
        estimated_duration=5,
        progress=40,
        priority="HIGH",
        is_critical=True,
        slack_working_days=0,
        predecessor_count=2,
        successor_count=1,
        has_resource_conflict=True,
        worker_active_workload=3,
        reported_delays_count=1,
        vendor_involved=False
    )
    
    vec = extract_features(task)
    assert len(vec) == len(FEATURE_NAMES)
    assert len(vec) == 12
    # estimated_duration = 5
    assert vec[0] == 5.0
    # remaining_duration = 5 * (1 - 0.4) = 3.0
    assert vec[1] == 3.0
    # progress = 40.0
    assert vec[2] == 40.0
    # priority HIGH = 3.0
    assert vec[3] == 3.0
    # is_critical = 1.0
    assert vec[4] == 1.0
    # slack = 0.0
    assert vec[5] == 0.0
    # has_conflict = 1.0
    assert vec[8] == 1.0

def test_temporal_train_test_split():
    X, y, timestamps = generate_benchmark_fixtures(n_samples=100, random_seed=42)
    assert len(X) == 100
    assert len(y) == 100
    assert len(timestamps) == 100
    
    X_train, y_train, X_test, y_test = temporal_train_test_split(X, y, timestamps, test_ratio=0.25)
    assert len(X_train) == 75
    assert len(X_test) == 25
    assert len(y_train) == 75
    assert len(y_test) == 25

def test_pipeline_training_and_evaluation():
    X, y, timestamps = generate_benchmark_fixtures(n_samples=120, random_seed=42)
    X_train, y_train, X_test, y_test = temporal_train_test_split(X, y, timestamps, test_ratio=0.25)

    pipeline, metrics, _ = train_and_evaluate_pipeline(
        X_train, y_train, X_test, y_test, min_ready_samples=150
    )
    assert metrics.sample_size == 120
    assert metrics.train_size == 90
    assert metrics.test_size == 30
    assert metrics.model_accuracy > 0.5
    assert metrics.f1_score >= 0.0
    assert "tp" in metrics.confusion_matrix
    assert metrics.is_production_ready is False  # Sample threshold gate enforced below 150

def test_ml_status_endpoint():
    response = client.get("/ml/status")
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "NOT_READY"
    assert data["min_samples_required"] == 100
    assert "message" in data

def test_predict_delay_risk_endpoint():
    payload = {
        "task_id": 1,
        "task_name": "Requirements",
        "project_id": 1,
        "estimated_duration": 4,
        "progress": 50,
        "priority": "HIGH",
        "is_critical": True,
        "slack_working_days": 0,
        "predecessor_count": 0,
        "successor_count": 2,
        "has_resource_conflict": False,
        "worker_active_workload": 1,
        "reported_delays_count": 0,
        "vendor_involved": False
    }
    response = client.post("/ml/predict-delay-risk", json=payload)
    assert response.status_code == 200
    data = response.json()
    assert data["target"] == "TASK_DELAY_RISK"
    assert data["task_id"] == 1
    assert data["status"] == "NOT_READY"
    assert data["risk_level"] == "UNASSESSED"
    assert data["delay_risk_score"] is None # Governance: Not fabricated
    assert len(data["contributing_factors"]) > 0

def test_evaluate_pipeline_endpoint():
    response = client.post("/ml/evaluate-pipeline")
    assert response.status_code == 200
    data = response.json()
    assert data["sample_size"] == 200
    assert data["model_accuracy"] > 0.0
    assert data["duration_mae"] is not None
    assert data["duration_rmse"] is not None
    assert "confusion_matrix" in data


def test_train_retrain_metrics_and_calibrated_prediction_flow():
    # Generate 24 chronological historical samples and override threshold for pipeline integration test
    samples = []
    for i in range(24):
        delayed = i % 3 == 0
        samples.append({
            "task_id": i + 1,
            "task_name": f"Milestone Task {i + 1}",
            "project_id": 10,
            "estimated_duration": 4 + (i % 5),
            "progress_at_checkpoint": 40 if delayed else 75,
            "priority": "HIGH" if delayed else "MEDIUM",
            "is_critical": delayed,
            "slack_working_days": 0 if delayed else 3,
            "predecessor_count": 2 if delayed else 1,
            "successor_count": 1,
            "has_resource_conflict": delayed,
            "worker_active_workload": 4 if delayed else 1,
            "reported_delays_count": 1 if delayed else 0,
            "vendor_involved": i % 4 == 0,
            "recorded_at": f"2026-0{(i // 9) + 1}-{(i % 20) + 1:02d}T10:00:00",
            "actual_duration_days": (4 + (i % 5)) + (3 if delayed else 0),
            "variance_working_days": 3 if delayed else 0,
            "was_delayed": delayed,
        })

    train_res = client.post("/ml/train", json={
        "samples": samples,
        "model_type": "logistic_regression",
        "min_samples_override": 20,
        "dataset_label": "synthetic_integration_fixture",
    })
    assert train_res.status_code == 200
    metrics = train_res.json()
    assert metrics["sample_size"] == 24
    assert metrics["dataset_label"] == "synthetic_integration_fixture"
    assert metrics["duration_mae"] >= 0.0
    assert metrics["duration_rmse"] >= 0.0

    retrain_res = client.post("/ml/retrain", json={
        "samples": samples,
        "model_type": "random_forest",
        "min_samples_override": 20,
        "dataset_label": "synthetic_integration_fixture",
    })
    assert retrain_res.status_code == 200

    pred_res = client.post("/ml/predict-delay-risk?real_sample_count=120", json={
        "task_id": 99,
        "task_name": "High Risk Deployment",
        "project_id": 10,
        "estimated_duration": 6,
        "progress": 30,
        "priority": "HIGH",
        "is_critical": True,
        "slack_working_days": 0,
        "predecessor_count": 2,
        "successor_count": 1,
        "has_resource_conflict": True,
        "worker_active_workload": 4,
        "reported_delays_count": 1,
        "vendor_involved": True,
    })
    assert pred_res.status_code == 200
    pred = pred_res.json()
    assert pred["status"] == "EVALUATED"
    assert 0.0 <= pred["delay_risk_score"] <= 1.0
    assert pred["predicted_duration_days"] >= 0.0
    assert 0.0 <= pred["resource_overload_risk"] <= 1.0
    assert 0.0 <= pred["project_completion_risk"] <= 1.0

    metrics_res = client.get("/ml/metrics")
    assert metrics_res.status_code == 200
    mon = metrics_res.json()
    assert mon["retrain_runs"] >= 1
    assert mon["ready_predictions_served"] >= 1
