package com.prs.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.time.LocalDateTime;

@Data
public class VendorDto {
    private Long id;
    @Size(max = 100, message = "Vendor name cannot exceed 100 characters.")
    private String name;
    @Size(max = 150, message = "Company name cannot exceed 150 characters.")
    private String company;
    @Email(message = "Invalid email address format.")
    private String email;
    private String phone;
    private String services;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
