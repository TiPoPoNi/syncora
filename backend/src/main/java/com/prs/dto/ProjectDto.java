package com.prs.dto;

import com.prs.entity.Priority;
import com.prs.entity.ProjectStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class ProjectDto {
    private Long id;
    @Size(max = 100, message = "Project name cannot exceed 100 characters.")
    private String name;
    @Size(max = 2000, message = "Description cannot exceed 2000 characters.")
    private String description;
    private Long clientId;
    private String clientName;
    private Long managerId;
    private String managerName;
    private LocalDate startDate;
    private LocalDate deadline;
    private Priority priority;
    private ProjectStatus status;
    @Min(value = 0, message = "Progress must be between 0 and 100.")
    @Max(value = 100, message = "Progress must be between 0 and 100.")
    private Integer progress;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
