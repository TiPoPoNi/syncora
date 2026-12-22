package com.prs.dto;

import com.prs.entity.Priority;
import com.prs.entity.TaskStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class TaskDto {
    private Long id;
    private Long projectId;
    private String projectName;
    @Size(max = 150, message = "Task name cannot exceed 150 characters.")
    private String name;
    @Size(max = 2000, message = "Description cannot exceed 2000 characters.")
    private String description;
    private LocalDate startDate;
    private LocalDate deadline;
    @Min(value = 1, message = "Estimated duration must be at least 1 working day.")
    @Max(value = 3650, message = "Estimated duration cannot exceed 3650 working days.")
    private Integer estimatedDuration;
    private LocalDate plannedStartDate;
    private LocalDate plannedFinishDate;
    private Priority priority;
    private TaskStatus status;
    @Min(value = 0, message = "Progress must be between 0 and 100.")
    @Max(value = 100, message = "Progress must be between 0 and 100.")
    private Integer progress;
    private Long assignedWorkerId;
    private String assignedWorkerName;
    private String assignedWorkerSkills;
    private Integer predecessorCount;
    private Integer successorCount;
    private Boolean isBlocked;
    private String blockedReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
