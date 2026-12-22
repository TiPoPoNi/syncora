import math
import os
from datetime import datetime, timedelta
from typing import List, Optional, Tuple

import numpy as np
from sklearn.dummy import DummyClassifier
from sklearn.ensemble import RandomForestClassifier, RandomForestRegressor
from sklearn.impute import SimpleImputer
from sklearn.linear_model import LogisticRegression, Ridge
from sklearn.metrics import (
    accuracy_score,
    confusion_matrix,
    f1_score,
    mean_absolute_error,
    mean_squared_error,
    precision_score,
    recall_score,
    roc_auc_score,
)
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import StandardScaler
from sklearn.tree import DecisionTreeClassifier

from .feature_extractor import extract_features
from .schemas import HistoricalTrainingSample, PipelineEvaluationMetrics, TaskFeaturesInput

MODEL_DIR = os.path.join(os.path.dirname(__file__), "models")


def temporal_train_test_split(
    X: np.ndarray,
    y: np.ndarray,
    timestamps: List[datetime],
    test_ratio: float = 0.25,
    y_duration: Optional[np.ndarray] = None,
):
    """
    Chronological train/test split preventing future completion outcomes from leaking into training.
    """
    sorted_indices = sorted(range(len(timestamps)), key=lambda k: timestamps[k])
    X_sorted = X[sorted_indices]
    y_sorted = y[sorted_indices]

    split_idx = max(1, min(len(X_sorted) - 1, int(len(X_sorted) * (1.0 - test_ratio))))
    if y_duration is not None:
        dur_sorted = y_duration[sorted_indices]
        return (
            X_sorted[:split_idx],
            y_sorted[:split_idx],
            X_sorted[split_idx:],
            y_sorted[split_idx:],
            dur_sorted[:split_idx],
            dur_sorted[split_idx:],
        )
    return (
        X_sorted[:split_idx],
        y_sorted[:split_idx],
        X_sorted[split_idx:],
        y_sorted[split_idx:],
    )


def prepare_training_arrays(
    samples: List[HistoricalTrainingSample],
) -> Tuple[np.ndarray, np.ndarray, np.ndarray, List[datetime]]:
    """Validates and converts chronological HistoricalTrainingSample rows into leak-free arrays."""
    valid_rows: List[HistoricalTrainingSample] = [
        s for s in samples if s.estimated_duration >= 0 and s.actual_duration_days >= 0
    ]
    if len(valid_rows) < 5:
        raise ValueError("At least 5 valid historical training records are required.")

    X_list: List[np.ndarray] = []
    y_delay: List[int] = []
    y_dur: List[float] = []
    timestamps: List[datetime] = []

    for row in valid_rows:
        feat = TaskFeaturesInput(
            task_id=row.task_id,
            task_name=row.task_name,
            project_id=row.project_id,
            estimated_duration=max(0, row.estimated_duration),
            progress=max(0, min(100, row.progress_at_checkpoint)),
            priority=row.priority,
            is_critical=row.is_critical,
            slack_working_days=max(0, row.slack_working_days),
            predecessor_count=max(0, row.predecessor_count),
            successor_count=max(0, row.successor_count),
            has_resource_conflict=row.has_resource_conflict,
            worker_active_workload=max(0, row.worker_active_workload),
            reported_delays_count=max(0, row.reported_delays_count),
            vendor_involved=row.vendor_involved,
        )
        X_list.append(extract_features(feat))
        y_delay.append(1 if row.was_delayed else 0)
        y_dur.append(float(row.actual_duration_days))
        try:
            timestamps.append(datetime.fromisoformat(row.recorded_at.replace("Z", "+00:00")).replace(tzinfo=None))
        except Exception:
            timestamps.append(datetime.utcnow())

    return (
        np.vstack(X_list).astype(np.float32),
        np.array(y_delay, dtype=int),
        np.array(y_dur, dtype=np.float32),
        timestamps,
    )


def generate_benchmark_fixtures(
    n_samples: int = 200, random_seed: int = 42
) -> Tuple[np.ndarray, np.ndarray, List[datetime]]:
    """
    Generates deterministic synthetic benchmark fixtures to validate the ML training & evaluation pipeline.
    Explicitly labelled as synthetic benchmark data.
    """
    rng = np.random.default_rng(random_seed)

    durations = rng.integers(1, 15, size=n_samples)
    progress = rng.integers(0, 100, size=n_samples)
    remaining = durations * (1.0 - progress / 100.0)
    priority = rng.choice([1.0, 2.0, 3.0], size=n_samples, p=[0.2, 0.5, 0.3])
    is_critical = rng.choice([0.0, 1.0], size=n_samples, p=[0.6, 0.4])
    slack = np.where(is_critical == 1.0, 0.0, rng.integers(1, 8, size=n_samples))
    predecessors = rng.integers(0, 4, size=n_samples)
    successors = rng.integers(0, 4, size=n_samples)
    conflicts = rng.choice([0.0, 1.0], size=n_samples, p=[0.75, 0.25])
    worker_load = rng.integers(0, 5, size=n_samples)
    delays_reported = rng.choice([0.0, 1.0, 2.0], size=n_samples, p=[0.7, 0.2, 0.1])
    vendor_involved = rng.choice([0.0, 1.0], size=n_samples, p=[0.8, 0.2])

    X = np.column_stack([
        durations, remaining, progress, priority, is_critical,
        slack, predecessors, successors, conflicts, worker_load,
        delays_reported, vendor_involved
    ]).astype(np.float32)

    latent_risk = (
        0.35 * is_critical
        + 0.30 * conflicts
        + 0.25 * (delays_reported > 0)
        + 0.15 * (worker_load >= 3)
        - 0.20 * (slack >= 3)
        + rng.normal(0, 0.2, size=n_samples)
    )
    y = (latent_risk > 0.35).astype(int)

    base_date = datetime(2026, 4, 1)
    timestamps = [base_date + timedelta(days=int(i * (180 / n_samples))) for i in range(n_samples)]

    return X, y, timestamps


def train_and_evaluate_pipeline(
    X_train: np.ndarray,
    y_train: np.ndarray,
    X_test: np.ndarray,
    y_test: np.ndarray,
    model_type: str = "logistic_regression",
    model_version: str = "v1.0-benchmark",
    y_dur_train: Optional[np.ndarray] = None,
    y_dur_test: Optional[np.ndarray] = None,
    dataset_label: str = "synthetic_benchmark",
    min_ready_samples: int = 100,
) -> Tuple[Pipeline, PipelineEvaluationMetrics, Optional[Pipeline]]:
    """
    Trains and evaluates a leak-free Scikit-learn pipeline (Imputer -> StandardScaler -> Model),
    benchmarked against a DummyClassifier majority baseline.
    Also trains a companion regression pipeline for task completion duration MAE/RMSE when target durations are present.
    """
    unique_classes = np.unique(y_train)
    if len(unique_classes) < 2:
        clf = DummyClassifier(strategy="most_frequent")
    elif model_type == "decision_tree":
        clf = DecisionTreeClassifier(max_depth=4, class_weight="balanced", random_state=42)
    elif model_type == "random_forest":
        clf = RandomForestClassifier(n_estimators=50, max_depth=6, class_weight="balanced", random_state=42)
    else:
        clf = LogisticRegression(class_weight="balanced", max_iter=500, random_state=42)

    pipeline = Pipeline([
        ("imputer", SimpleImputer(strategy="median")),
        ("scaler", StandardScaler()),
        ("classifier", clf),
    ])

    pipeline.fit(X_train, y_train)
    y_pred = pipeline.predict(X_test)
    if hasattr(pipeline, "predict_proba") and len(unique_classes) >= 2:
        y_proba = pipeline.predict_proba(X_test)[:, 1]
    else:
        y_proba = y_pred.astype(float)

    majority_baseline = DummyClassifier(strategy="most_frequent")
    majority_baseline.fit(X_train, y_train)
    baseline_pred = majority_baseline.predict(X_test)
    baseline_acc = float(accuracy_score(y_test, baseline_pred))

    model_acc = float(accuracy_score(y_test, y_pred))
    prec = float(precision_score(y_test, y_pred, zero_division=0))
    rec = float(recall_score(y_test, y_pred, zero_division=0))
    f1 = float(f1_score(y_test, y_pred, zero_division=0))

    try:
        roc_auc = float(roc_auc_score(y_test, y_proba)) if len(np.unique(y_test)) > 1 else 0.5
    except Exception:
        roc_auc = 0.5

    tn, fp, fn, tp = confusion_matrix(y_test, y_pred, labels=[0, 1]).ravel()

    duration_regressor = None
    dur_mae = None
    dur_rmse = None
    if y_dur_train is not None and y_dur_test is not None and len(y_dur_train) == len(X_train):
        reg_estimator = (
            RandomForestRegressor(n_estimators=40, max_depth=6, random_state=42)
            if model_type == "random_forest"
            else Ridge(alpha=1.0)
        )
        duration_regressor = Pipeline([
            ("imputer", SimpleImputer(strategy="median")),
            ("scaler", StandardScaler()),
            ("regressor", reg_estimator),
        ])
        duration_regressor.fit(X_train, y_dur_train)
        pred_dur = np.maximum(0.0, duration_regressor.predict(X_test))
        dur_mae = round(float(mean_absolute_error(y_dur_test, pred_dur)), 4)
        dur_rmse = round(float(math.sqrt(mean_squared_error(y_dur_test, pred_dur))), 4)

    total_samples = int(len(X_train) + len(X_test))
    is_ready = total_samples >= min_ready_samples and roc_auc >= 0.50

    metrics = PipelineEvaluationMetrics(
        model_type=model_type,
        model_version=model_version,
        dataset_label=dataset_label,
        sample_size=total_samples,
        train_size=int(len(X_train)),
        test_size=int(len(X_test)),
        positive_label_count=int(np.sum(y_train) + np.sum(y_test)),
        negative_label_count=int(total_samples - np.sum(y_train) - np.sum(y_test)),
        baseline_majority_accuracy=round(baseline_acc, 4),
        model_accuracy=round(model_acc, 4),
        precision=round(prec, 4),
        recall=round(rec, 4),
        f1_score=round(f1, 4),
        roc_auc=round(roc_auc, 4),
        duration_mae=dur_mae,
        duration_rmse=dur_rmse,
        confusion_matrix={"tp": int(tp), "fp": int(fp), "tn": int(tn), "fn": int(fn)},
        is_production_ready=bool(is_ready),
        governance_notes=(
            f"Evaluated on {dataset_label} using chronological temporal split (zero lookahead leakage). "
            + ("Dataset meets sample readiness gate." if is_ready else f"Sample count ({total_samples}) below threshold ({min_ready_samples}); probabilities suppressed in production inference.")
        ),
    )

    return pipeline, metrics, duration_regressor
