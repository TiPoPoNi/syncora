package com.prs.controller;

import com.prs.dto.TaskDependencyDto;
import com.prs.service.TaskDependencyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor

public class TaskDependencyController {

    private final TaskDependencyService service;

    @GetMapping("/tasks/{taskId}/dependencies")
    public ResponseEntity<List<TaskDependencyDto>> getDependencies(@PathVariable Long taskId) {
        return ResponseEntity.ok(service.getDependencies(taskId));
    }

    @GetMapping("/tasks/{taskId}/dependency-details")
    public ResponseEntity<com.prs.dto.TaskDependencyDetailsDto> getDependencyDetails(@PathVariable Long taskId) {
        return ResponseEntity.ok(service.getDependencyDetails(taskId));
    }

    @PostMapping("/tasks/{taskId}/dependencies")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER', 'API_CLIENT') and @apiScope.has('tasks:write', 'schedules:write')")
    public ResponseEntity<?> addDependency(@PathVariable Long taskId, @Valid @RequestBody TaskDependencyDto dto) {
        try {
            return ResponseEntity.ok(service.addDependency(taskId, dto));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("message", e.getMessage()));
        }
    }

    @DeleteMapping("/dependencies/{dependencyId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER', 'API_CLIENT') and @apiScope.has('tasks:write', 'schedules:write')")
    public ResponseEntity<Void> removeDependency(@PathVariable Long dependencyId) {
        service.removeDependency(dependencyId);
        return ResponseEntity.ok().build();
    }
}
