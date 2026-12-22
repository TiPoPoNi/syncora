package com.prs.scheduler;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResourceConflict {
    private String resource;
    private String conflictingTask1;
    private String conflictingTask2;
    private LocalDate overlapStart;
    private LocalDate overlapEnd;
    private String conflictType;
    private String severity;
    private Integer totalAllocationPercentage;
    private String recommendation;

    // Stable database identifiers to prevent duplicate task-name or worker-name collisions
    private Long workerId;
    private Long taskId1;
    private Long taskId2;
    private Long projectId1;
    private Long projectId2;
    private Double overlapHoursPerDay;

    public ResourceConflict(
            String resource,
            String conflictingTask1,
            String conflictingTask2,
            LocalDate overlapStart,
            LocalDate overlapEnd) {
        this(resource, conflictingTask1, conflictingTask2, overlapStart, overlapEnd,
                "RESOURCE_OVERLAP", "HIGH", 200,
                "Reassign or reschedule one conflicting task to remove resource overlap.",
                null, null, null, null, null, 16.0);
    }

    public ResourceConflict(
            String resource,
            String conflictingTask1,
            String conflictingTask2,
            LocalDate overlapStart,
            LocalDate overlapEnd,
            String conflictType,
            String severity,
            Integer totalAllocationPercentage,
            String recommendation) {
        this(resource, conflictingTask1, conflictingTask2, overlapStart, overlapEnd,
                conflictType, severity, totalAllocationPercentage, recommendation,
                null, null, null, null, null, null);
    }
}
