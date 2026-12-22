package com.prs.dto;

import com.prs.entity.AssignmentType;
import com.prs.entity.TaskStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import java.time.LocalDateTime;

@Data
public class TaskAssignmentDto {
    private Long id;
    private Long taskId;
    private String taskName;
    private Long workerId;
    private String workerName;
    private Long vendorId;
    private String vendorName;
    private AssignmentType assignmentType;
    @Min(value = 1, message = "Allocation percentage must be at least 1%.")
    @Max(value = 100, message = "Allocation percentage cannot exceed 100%.")
    private Integer allocationPercentage;
    private Boolean allowOverAllocation;
    private TaskStatus status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
