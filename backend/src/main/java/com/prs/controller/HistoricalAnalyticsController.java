package com.prs.controller;

import com.prs.dto.CompleteTaskRequest;
import com.prs.dto.HistoricalOutcomesDto;
import com.prs.dto.TaskDelayRiskDto;
import com.prs.entity.TaskOutcomeRecord;
import com.prs.service.HistoricalAnalyticsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor

public class HistoricalAnalyticsController {

    private final HistoricalAnalyticsService analyticsService;

    @PostMapping("/tasks/{taskId}/complete")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<TaskOutcomeRecord> completeTask(
            @PathVariable Long taskId,
            @Valid @RequestBody CompleteTaskRequest request) {
        TaskOutcomeRecord outcome = analyticsService.completeTask(taskId, request);
        return ResponseEntity.ok(outcome);
    }

    @GetMapping("/analytics/historical-outcomes")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER', 'WORKER', 'CLIENT')")
    public ResponseEntity<HistoricalOutcomesDto> getHistoricalOutcomes(
            @RequestParam(required = false) Long projectId) {
        HistoricalOutcomesDto outcomes = analyticsService.getHistoricalOutcomes(projectId);
        return ResponseEntity.ok(outcomes);
    }

    @GetMapping("/projects/{projectId}/delay-risk")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER', 'TEAM_MEMBER', 'WORKER', 'CLIENT')")
    public ResponseEntity<List<TaskDelayRiskDto>> getProjectDelayRisk(
            @PathVariable Long projectId) {
        List<TaskDelayRiskDto> riskList = analyticsService.getProjectDelayRisk(projectId);
        return ResponseEntity.ok(riskList);
    }

    @PostMapping("/analytics/ml/train")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<Map<String, Object>> trainMlModel(
            @RequestParam(defaultValue = "logistic_regression") String modelType) {
        return ResponseEntity.ok(analyticsService.triggerMlTraining(modelType, false));
    }

    @PostMapping("/analytics/ml/retrain")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER')")
    public ResponseEntity<Map<String, Object>> retrainMlModel(
            @RequestParam(defaultValue = "logistic_regression") String modelType) {
        return ResponseEntity.ok(analyticsService.triggerMlTraining(modelType, true));
    }

    @GetMapping("/analytics/ml/metrics")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER', 'TEAM_MEMBER', 'WORKER')")
    public ResponseEntity<Map<String, Object>> getMlMonitoringMetrics() {
        return ResponseEntity.ok(analyticsService.getMlMonitoringStatus());
    }
}
