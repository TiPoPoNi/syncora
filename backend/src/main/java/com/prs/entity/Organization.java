package com.prs.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.time.LocalDateTime;

@Data
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "organizations")
public class Organization {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, unique = true, length = 100)
    private String slug;

    @Column(nullable = false, length = 20)
    private String status = "ACTIVE"; // 'ACTIVE', 'SUSPENDED'

    @Column(name = "org_code", length = 10)
    private String orgCode;

    @Column(name = "employee_id_counter")
    private Integer employeeIdCounter = 0;

    @Column(name = "weekend_days", length = 64)
    private String weekendDays = "SATURDAY,SUNDAY";

    @Column(name = "daily_working_hours")
    private Integer dailyWorkingHours = 8;

    @Column(name = "time_zone", length = 64)
    private String timeZone = "Asia/Kolkata";

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
        if (status == null) status = "ACTIVE";
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
