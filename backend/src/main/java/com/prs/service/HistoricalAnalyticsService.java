package com.prs.service;

import com.prs.ai.AiServiceClient;
import com.prs.cpm.CriticalPathResult;
import com.prs.cpm.CriticalPathService;
import com.prs.dto.CompleteTaskRequest;
import com.prs.dto.HistoricalOutcomesDto;
import com.prs.dto.TaskDelayRiskDto;
import com.prs.entity.*;
import com.prs.repository.*;
import com.prs.scheduler.ConflictDetector;
import com.prs.scheduler.ResourceConflict;
import com.prs.scheduler.WorkingDayCalculator;
import com.prs.tenant.TenantAuthorizationHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class HistoricalAnalyticsService {

    private final TaskRepository taskRepository;
    private final ProjectRepository projectRepository;
    private final TaskOutcomeRecordRepository outcomeRepository;
    private final TaskDelayPredictionRepository predictionRepository;
    private final TaskAssignmentRepository assignmentRepository;
    private final TaskDelayRepository delayRepository;
    private final TaskDependencyRepository dependencyRepository;
    private final WorkingDayCalculator workingDayCalculator;
    private final CriticalPathService criticalPathService;
    private final NotificationService notificationService;
    private final DeliverableManagementService deliverableManagementService;
    private final AiServiceClient aiServiceClient;
    private final ConflictDetector conflictDetector;
    private final TenantAuthorizationHelper tenantAuthorizationHelper;

    public static final int MIN_REQUIRED_TRAINING_SAMPLES = 100;

    @Value("${app.ml.min-training-samples:100}")
    private int minRequiredTrainingSamples = MIN_REQUIRED_TRAINING_SAMPLES;

    /**
     * Mark a task completed, computing actual working-day duration and archiving immutable outcome.
     */
    @Transactional
    public TaskOutcomeRecord completeTask(Long taskId, CompleteTaskRequest request) {
        Task task = taskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Task not found with ID: " + taskId));

        // Enforce mandatory deliverable approval gates
        deliverableManagementService.validateTaskCanBeCompleted(task);

        LocalDate actualFinish = request.getActualFinishDate();
        LocalDate actualStart = request.getActualStartDate() != null ? request.getActualStartDate() : task.getPlannedStartDate();
        if (actualStart == null) {
            actualStart = task.getStartDate() != null ? task.getStartDate() : actualFinish;
        }

        task.setStatus(TaskStatus.COMPLETED);
        task.setProgress(100);
        task.setActualStartDate(actualStart);
        task.setActualFinishDate(actualFinish);
        taskRepository.save(task);

        LocalDate plannedFinish = task.getPlannedFinishDate() != null ? task.getPlannedFinishDate() : actualFinish;
        LocalDate plannedStart = task.getPlannedStartDate() != null ? task.getPlannedStartDate() : actualStart;

        int plannedDuration = task.getEstimatedDuration() != null ? task.getEstimatedDuration() : 1;
        int actualDuration = Math.max(1, workingDayCalculator.calculateWorkingDaysBetween(actualStart, actualFinish) + 1);
        int varianceDays = workingDayCalculator.calculateWorkingDaysBetween(plannedFinish, actualFinish);
        boolean isDelayed = actualFinish.isAfter(plannedFinish);

        // Fetch primary delay reason if available
        List<TaskDelay> delays = delayRepository.findByTaskId(taskId);
        String reason = request.getPrimaryDelayReason();
        if (reason == null && !delays.isEmpty()) {
            reason = delays.get(0).getDelayReason();
        }

        // Fetch assigned worker
        Worker worker = null;
        List<TaskAssignment> assignments = assignmentRepository.findByTaskId(taskId);
        for (TaskAssignment a : assignments) {
            if (a.getWorker() != null) {
                worker = a.getWorker();
                break;
            }
        }

        // Check if task was on critical path
        boolean wasCritical = false;
        try {
            List<Task> projectTasks = taskRepository.findByProjectId(task.getProject().getId());
            List<TaskDependency> deps = dependencyRepository.findBySuccessorTaskProjectId(task.getProject().getId());
            CriticalPathResult cpm = criticalPathService.calculate(task.getProject().getStartDate(), projectTasks, deps);
            wasCritical = cpm.getCriticalTaskIds().contains(taskId);
        } catch (Exception e) {
            log.debug("CPM calculation skipped for outcome: {}", e.getMessage());
        }

        TaskOutcomeRecord outcome = TaskOutcomeRecord.builder()
                .task(task)
                .project(task.getProject())
                .taskName(task.getName())
                .plannedStartDate(plannedStart)
                .plannedFinishDate(plannedFinish)
                .actualStartDate(actualStart)
                .actualFinishDate(actualFinish)
                .plannedDuration(plannedDuration)
                .actualDuration(actualDuration)
                .varianceWorkingDays(varianceDays)
                .isDelayed(isDelayed)
                .primaryDelayReason(reason)
                .totalDelaysReported(delays.size())
                .assignedWorker(worker)
                .wasCriticalPath(wasCritical)
                .recordedAt(LocalDateTime.now())
                .build();

        TaskOutcomeRecord savedOutcome = outcomeRepository.save(outcome);

        if (task.getProject() != null && task.getProject().getManager() != null) {
            notificationService.sendNotification(
                    task.getProject().getManager(),
                    com.prs.entity.NotificationEventType.MILESTONE_COMPLETED,
                    "Task Completed: " + task.getName(),
                    String.format("Task '%s' in project '%s' has been marked COMPLETED (Schedule Variance: %+dd).",
                            task.getName(), task.getProject().getName(), varianceDays),
                    task.getProject().getId(),
                    task.getId()
            );
        }

        return savedOutcome;
    }

    /**
     * Get historical project completion statistics and reliability metrics.
     */
    @Transactional(readOnly = true)
    public HistoricalOutcomesDto getHistoricalOutcomes(Long projectId) {
        Long tenantId = com.prs.tenant.TenantContext.getTenantId();
        List<TaskOutcomeRecord> outcomes;
        if (projectId != null) {
            outcomes = outcomeRepository.findByProjectId(projectId);
        } else if (tenantId != null) {
            outcomes = outcomeRepository.findByProjectOrganizationId(tenantId);
        } else {
            outcomes = outcomeRepository.findAll();
        }

        long total = outcomes.size();
        long delayed = outcomes.stream().filter(TaskOutcomeRecord::getIsDelayed).count();
        long onTime = total - delayed;
        double onTimeRate = total > 0 ? (double) onTime / total * 100.0 : 0.0;

        double avgVariance = total > 0
                ? outcomes.stream().mapToInt(o -> o.getVarianceWorkingDays() != null ? o.getVarianceWorkingDays() : 0).average().orElse(0.0)
                : 0.0;

        // Group delay reasons
        Map<String, Long> reasons = outcomes.stream()
                .filter(TaskOutcomeRecord::getIsDelayed)
                .map(TaskOutcomeRecord::getPrimaryDelayReason)
                .filter(Objects::nonNull)
                .collect(Collectors.groupingBy(r -> r, Collectors.counting()));

        // Group worker reliability
        Map<String, List<TaskOutcomeRecord>> byWorker = outcomes.stream()
                .filter(o -> o.getAssignedWorker() != null)
                .collect(Collectors.groupingBy(o -> o.getAssignedWorker().getName()));

        List<HistoricalOutcomesDto.WorkerReliabilityDto> workerStats = new ArrayList<>();
        for (Map.Entry<String, List<TaskOutcomeRecord>> entry : byWorker.entrySet()) {
            long wTotal = entry.getValue().size();
            long wDelayed = entry.getValue().stream().filter(TaskOutcomeRecord::getIsDelayed).count();
            double wRate = wTotal > 0 ? (double) (wTotal - wDelayed) / wTotal * 100.0 : 0.0;
            workerStats.add(HistoricalOutcomesDto.WorkerReliabilityDto.builder()
                    .workerName(entry.getKey())
                    .totalTasks(wTotal)
                    .delayedTasks(wDelayed)
                    .onTimeRatePercent(Math.round(wRate * 10.0) / 10.0)
                    .build());
        }

        List<HistoricalOutcomesDto.TaskOutcomeSummaryDto> recent = outcomes.stream()
                .sorted(Comparator.comparing(TaskOutcomeRecord::getRecordedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(10)
                .map(o -> HistoricalOutcomesDto.TaskOutcomeSummaryDto.builder()
                        .id(o.getId())
                        .taskId(o.getTask() != null ? o.getTask().getId() : null)
                        .taskName(o.getTaskName())
                        .projectName(o.getProject() != null ? o.getProject().getName() : null)
                        .plannedFinishDate(o.getPlannedFinishDate())
                        .actualFinishDate(o.getActualFinishDate())
                        .varianceWorkingDays(o.getVarianceWorkingDays() != null ? o.getVarianceWorkingDays() : 0)
                        .delayed(o.getIsDelayed())
                        .delayReason(o.getPrimaryDelayReason())
                        .workerName(o.getAssignedWorker() != null ? o.getAssignedWorker().getName() : "Unassigned")
                        .build())
                .collect(Collectors.toList());

        return HistoricalOutcomesDto.builder()
                .totalCompletedTasks(total)
                .onTimeTasks(onTime)
                .delayedTasks(delayed)
                .onTimeRatePercent(Math.round(onTimeRate * 10.0) / 10.0)
                .averageVarianceDays(Math.round(avgVariance * 10.0) / 10.0)
                .delayReasonsDistribution(reasons)
                .workerReliability(workerStats)
                .recentOutcomes(recent)
                .build();
    }

    @Transactional
    public Map<String, Object> triggerMlTraining(String modelType, boolean retrain) {
        Optional<Long> tenantOpt = tenantAuthorizationHelper.resolveAuthorizedTenantId();
        List<TaskOutcomeRecord> records = tenantOpt
                .map(outcomeRepository::findByProjectOrganizationId)
                .orElseGet(outcomeRepository::findAll);

        if (records.size() < 5) {
            return Map.of(
                    "status", "NOT_READY",
                    "sampleCount", records.size(),
                    "minSamplesRequired", minRequiredTrainingSamples,
                    "message", "At least 5 recorded TaskOutcomeRecord rows are required before model pipeline execution."
            );
        }

        List<Map<String, Object>> trainingSamples = records.stream()
                .sorted(Comparator.comparing(TaskOutcomeRecord::getRecordedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(r -> {
                    Task t = r.getTask();
                    List<TaskAssignment> assigns = t != null ? assignmentRepository.findByTaskId(t.getId()) : Collections.emptyList();
                    boolean vendorInvolved = assigns.stream().anyMatch(a -> a.getAssignmentType() == AssignmentType.VENDOR);
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("task_id", t != null ? t.getId() : r.getId());
                    m.put("task_name", r.getTaskName());
                    m.put("project_id", r.getProject() != null ? r.getProject().getId() : 0L);
                    m.put("estimated_duration", r.getPlannedDuration() != null ? Math.max(0, r.getPlannedDuration()) : 1);
                    m.put("progress_at_checkpoint", 50);
                    m.put("priority", t != null && t.getPriority() != null ? t.getPriority().name() : "MEDIUM");
                    m.put("is_critical", Boolean.TRUE.equals(r.getWasCriticalPath()));
                    m.put("slack_working_days", Boolean.TRUE.equals(r.getWasCriticalPath()) ? 0 : 2);
                    m.put("predecessor_count", t != null ? dependencyRepository.findBySuccessorTaskId(t.getId()).size() : 0);
                    m.put("successor_count", t != null ? dependencyRepository.findByPredecessorTaskId(t.getId()).size() : 0);
                    m.put("has_resource_conflict", r.getTotalDelaysReported() != null && r.getTotalDelaysReported() > 1);
                    m.put("worker_active_workload", assigns.size());
                    m.put("reported_delays_count", r.getTotalDelaysReported() != null ? r.getTotalDelaysReported() : 0);
                    m.put("vendor_involved", vendorInvolved);
                    m.put("recorded_at", (r.getRecordedAt() != null ? r.getRecordedAt() : LocalDateTime.now()).toString());
                    m.put("actual_duration_days", r.getActualDuration() != null ? Math.max(0, r.getActualDuration()) : 1);
                    m.put("variance_working_days", r.getVarianceWorkingDays() != null ? r.getVarianceWorkingDays() : 0);
                    m.put("was_delayed", Boolean.TRUE.equals(r.getIsDelayed()));
                    return m;
                })
                .collect(Collectors.toList());

        Map<String, Object> payload = Map.of(
                "samples", trainingSamples,
                "model_type", modelType != null && !modelType.isBlank() ? modelType : "logistic_regression",
                "min_samples_override", minRequiredTrainingSamples,
                "dataset_label", "historical_outcomes"
        );
        return retrain ? aiServiceClient.retrainMlModel(payload) : aiServiceClient.trainMlModel(payload);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getMlMonitoringStatus() {
        Optional<Long> tenantOpt = tenantAuthorizationHelper.resolveAuthorizedTenantId();
        long completedCount = tenantOpt
                .map(outcomeRepository::countByProjectOrganizationId)
                .orElseGet(outcomeRepository::count);
        Map<String, Object> status = new LinkedHashMap<>(aiServiceClient.getMlMetrics());
        status.put("observedTaskOutcomeCount", completedCount);
        status.put("configuredReadinessThreshold", minRequiredTrainingSamples);
        status.put("isThresholdMet", completedCount >= minRequiredTrainingSamples);
        return status;
    }

    /**
     * Get delay risk estimates for active project tasks, strictly distinguishing deterministic status from ML risk.
     */
    @Transactional(readOnly = true)
    public List<TaskDelayRiskDto> getProjectDelayRisk(Long projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new IllegalArgumentException("Project not found with ID: " + projectId));
        tenantAuthorizationHelper.assertEntityBelongsToActiveTenant(project.getOrganization(), "Project");

        List<Task> tasks = taskRepository.findByProjectId(projectId);
        List<TaskDependency> deps = dependencyRepository.findBySuccessorTaskProjectId(projectId);
        List<TaskAssignment> projectAssignments = assignmentRepository.findByTaskProjectId(projectId);
        List<ResourceConflict> conflicts = conflictDetector.detectConflicts(tasks, projectAssignments);
        Set<Long> conflictedTaskIds = new HashSet<>();
        for (ResourceConflict c : conflicts) {
            if (c.getTaskId1() != null) conflictedTaskIds.add(c.getTaskId1());
            if (c.getTaskId2() != null) conflictedTaskIds.add(c.getTaskId2());
        }

        CriticalPathResult cpm = null;
        try {
            cpm = criticalPathService.calculate(project.getStartDate(), tasks, deps);
        } catch (Exception e) {
            log.warn("CPM calculation error during risk assessment: {}", e.getMessage());
        }

        Long tenantId = com.prs.tenant.TenantContext.getTenantId();
        long completedOutcomesCount = tenantId != null
                ? outcomeRepository.countByProjectOrganizationId(tenantId)
                : outcomeRepository.count();
        boolean mlReady = completedOutcomesCount >= minRequiredTrainingSamples;

        List<TaskDelayRiskDto> results = new ArrayList<>();

        for (Task task : tasks) {
            if (task.getStatus() == TaskStatus.COMPLETED) {
                continue;
            }

            boolean isCritical = false;
            int slack = 0;
            if (cpm != null) {
                isCritical = cpm.getCriticalTaskIds().contains(task.getId());
                slack = cpm.getTaskResults().stream()
                        .filter(r -> r.getTaskId() == task.getId())
                        .mapToInt(r -> r.getTotalSlack())
                        .findFirst()
                        .orElse(0);
            }

            boolean isProjectedDelayed = isCritical && task.getDeadline() != null && task.getPlannedFinishDate() != null
                    && task.getPlannedFinishDate().isAfter(task.getDeadline());

            String scheduleStatus = isProjectedDelayed ? "PROJECTED_DELAY" : (isCritical ? "CRITICAL_BOTTLENECK" : "ON_SCHEDULE");

            List<String> contributingFactors = new ArrayList<>();
            if (isCritical) contributingFactors.add("Task lies on the Critical Path (Float = 0 days)");
            if (task.getPriority() == Priority.HIGH || task.getPriority() == Priority.CRITICAL) {
                contributingFactors.add(task.getPriority().name() + " priority milestone");
            }
            if (conflictedTaskIds.contains(task.getId())) {
                contributingFactors.add("Resource overlap conflict active");
            }
            List<TaskDelay> delays = delayRepository.findByTaskId(task.getId());
            if (!delays.isEmpty()) contributingFactors.add(delays.size() + " delay(s) reported on this task");

            Double delayScore = null;
            Double predDuration = null;
            Double predDeviation = null;
            Double overloadRisk = null;
            Double projRisk = null;
            String mlStatus = mlReady ? "ENABLED" : "NOT_READY";
            String riskLevel = "UNASSESSED";
            String modelVersion = "None (Data Threshold Gate: " + completedOutcomesCount + "/" + minRequiredTrainingSamples + " completed tasks)";
            String limitations = "Active production dataset contains " + completedOutcomesCount
                    + " completed task records. A minimum of " + minRequiredTrainingSamples
                    + " verified task outcomes is required before probabilistic scoring activates.";

            if (mlReady) {
                List<TaskAssignment> taskAssigns = assignmentRepository.findByTaskId(task.getId());
                Map<String, Object> features = new LinkedHashMap<>();
                features.put("task_id", task.getId());
                features.put("task_name", task.getName());
                features.put("project_id", projectId);
                features.put("estimated_duration", task.getEstimatedDuration() != null ? task.getEstimatedDuration() : 1);
                features.put("progress", task.getProgress() != null ? task.getProgress() : 0);
                features.put("priority", task.getPriority() != null ? task.getPriority().name() : "MEDIUM");
                features.put("is_critical", isCritical);
                features.put("slack_working_days", slack);
                features.put("predecessor_count", dependencyRepository.findBySuccessorTaskId(task.getId()).size());
                features.put("successor_count", dependencyRepository.findByPredecessorTaskId(task.getId()).size());
                features.put("has_resource_conflict", conflictedTaskIds.contains(task.getId()));
                features.put("worker_active_workload", taskAssigns.size());
                features.put("reported_delays_count", delays.size());
                features.put("vendor_involved", taskAssigns.stream().anyMatch(a -> a.getAssignmentType() == AssignmentType.VENDOR));

                Map<String, Object> mlResp = aiServiceClient.predictMlDelayRisk(features, completedOutcomesCount);
                String aiStatus = String.valueOf(mlResp.getOrDefault("status", "NOT_READY"));
                if ("EVALUATED".equalsIgnoreCase(aiStatus) || "ENABLED".equalsIgnoreCase(aiStatus)) {
                    delayScore = toDoubleOrNull(mlResp.get("delay_risk_score"));
                    predDuration = toDoubleOrNull(mlResp.get("predicted_duration_days"));
                    predDeviation = toDoubleOrNull(mlResp.get("predicted_schedule_deviation_days"));
                    overloadRisk = toDoubleOrNull(mlResp.get("resource_overload_risk"));
                    projRisk = toDoubleOrNull(mlResp.get("project_completion_risk"));
                    mlStatus = aiStatus;
                    riskLevel = String.valueOf(mlResp.getOrDefault("risk_level", "UNASSESSED"));
                    modelVersion = String.valueOf(mlResp.getOrDefault("model_version", "v1.1-historical"));
                    limitations = String.valueOf(mlResp.getOrDefault("limitations", "ML estimates remain advisory."));
                } else {
                    mlStatus = aiStatus;
                    limitations = String.valueOf(mlResp.getOrDefault("limitations", limitations));
                }
            }

            results.add(TaskDelayRiskDto.builder()
                    .taskId(task.getId())
                    .taskName(task.getName())
                    .projectId(projectId)
                    .deterministicScheduleStatus(scheduleStatus)
                    .deterministicSlackDays(slack)
                    .isOnCriticalPath(isCritical)
                    .mlPredictionStatus(mlStatus)
                    .delayRiskScore(delayScore)
                    .predictedDurationDays(predDuration)
                    .predictedScheduleDeviationDays(predDeviation)
                    .resourceOverloadRisk(overloadRisk)
                    .projectCompletionRisk(projRisk)
                    .riskLevel(riskLevel)
                    .modelVersion(modelVersion)
                    .contributingFactors(contributingFactors)
                    .limitations(limitations)
                    .assessedAt(LocalDateTime.now())
                    .build());
        }

        return results;
    }

    private Double toDoubleOrNull(Object val) {
        if (val instanceof Number n) {
            return n.doubleValue();
        }
        return null;
    }
}
