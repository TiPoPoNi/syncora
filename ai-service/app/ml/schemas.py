from typing import Dict, List, Optional

from pydantic import BaseModel, Field


class TaskFeaturesInput(BaseModel):
    task_id: int
    task_name: str
    project_id: int
    estimated_duration: int = Field(default=1, ge=0)
    progress: int = Field(default=0, ge=0, le=100)
    priority: str = Field(default="MEDIUM")  # LOW, MEDIUM, HIGH, CRITICAL
    is_critical: bool = False
    slack_working_days: int = Field(default=0, ge=0)
    predecessor_count: int = Field(default=0, ge=0)
    successor_count: int = Field(default=0, ge=0)
    has_resource_conflict: bool = False
    worker_active_workload: int = Field(default=0, ge=0)
    reported_delays_count: int = Field(default=0, ge=0)
    vendor_involved: bool = False


class HistoricalTrainingSample(BaseModel):
    """Pre-completion features paired with terminal historical outcomes ordered chronologically."""
    task_id: int
    task_name: str
    project_id: int
    estimated_duration: int = Field(default=1, ge=0)
    progress_at_checkpoint: int = Field(default=0, ge=0, le=100)
    priority: str = Field(default="MEDIUM")
    is_critical: bool = False
    slack_working_days: int = Field(default=0, ge=0)
    predecessor_count: int = Field(default=0, ge=0)
    successor_count: int = Field(default=0, ge=0)
    has_resource_conflict: bool = False
    worker_active_workload: int = Field(default=0, ge=0)
    reported_delays_count: int = Field(default=0, ge=0)
    vendor_involved: bool = False
    recorded_at: str
    actual_duration_days: int = Field(default=1, ge=0)
    variance_working_days: int = 0
    was_delayed: bool


class TrainPipelineRequest(BaseModel):
    samples: List[HistoricalTrainingSample] = Field(default_factory=list)
    model_type: str = Field(default="logistic_regression")  # logistic_regression | random_forest | decision_tree
    min_samples_override: Optional[int] = Field(default=None, ge=5)
    dataset_label: str = Field(default="historical_outcomes")


class TaskDelayRiskPrediction(BaseModel):
    target: str = "TASK_DELAY_RISK"
    task_id: int
    task_name: str
    project_id: int
    status: str  # NOT_READY, EVALUATED, ENABLED
    delay_risk_score: Optional[float] = None
    predicted_duration_days: Optional[float] = None
    predicted_schedule_deviation_days: Optional[float] = None
    resource_overload_risk: Optional[float] = None
    project_completion_risk: Optional[float] = None
    risk_level: str  # LOW, MEDIUM, HIGH, UNASSESSED
    model_version: str
    contributing_factors: List[str]
    limitations: str
    prediction_timestamp: str


class PipelineEvaluationMetrics(BaseModel):
    model_type: str
    model_version: str
    dataset_label: str = "synthetic_benchmark"
    sample_size: int
    train_size: int
    test_size: int
    positive_label_count: int
    negative_label_count: int
    baseline_majority_accuracy: float
    model_accuracy: float
    precision: float
    recall: float
    f1_score: float
    roc_auc: float
    duration_mae: Optional[float] = None
    duration_rmse: Optional[float] = None
    confusion_matrix: Dict[str, int]
    is_production_ready: bool
    governance_notes: str
