package com.prs.dto;

import com.prs.entity.WorkerStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.time.LocalDateTime;

@Data
public class WorkerDto {
    private Long id;
    private Long userId;
    @Size(max = 100, message = "Worker name cannot exceed 100 characters.")
    private String name;
    @Email(message = "Invalid email address format.")
    private String email;
    @Size(max = 500, message = "Skills field cannot exceed 500 characters.")
    private String skills;
    @Min(value = 0, message = "Experience cannot be negative.")
    @Max(value = 80, message = "Experience cannot exceed 80 years.")
    private Integer experience;
    private WorkerStatus status;
    private Integer activeTaskCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
