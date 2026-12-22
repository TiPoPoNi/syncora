package com.prs.controller;

import com.prs.dto.WorkerDto;
import com.prs.service.WorkerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/workers")
@RequiredArgsConstructor

public class WorkerController {
    private final WorkerService workerService;

    @GetMapping
    @PreAuthorize("@apiScope.has('workers:read', 'workers:write', 'projects:read')")
    public List<WorkerDto> getAllWorkers() {
        return workerService.getAllWorkers();
    }

    @GetMapping("/{id}")
    @PreAuthorize("@apiScope.has('workers:read', 'workers:write', 'projects:read')")
    public WorkerDto getWorkerById(@PathVariable Long id) {
        return workerService.getWorkerById(id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER', 'API_CLIENT') and @apiScope.has('workers:write')")
    public WorkerDto createWorker(@Valid @RequestBody WorkerDto workerDto) {
        return workerService.createWorker(workerDto);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER', 'API_CLIENT') and @apiScope.has('workers:write')")
    public WorkerDto updateWorker(@PathVariable Long id, @Valid @RequestBody WorkerDto workerDto) {
        return workerService.updateWorker(id, workerDto);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER', 'API_CLIENT') and @apiScope.has('workers:write')")
    public ResponseEntity<?> deleteWorker(@PathVariable Long id) {
        workerService.deleteWorker(id);
        return ResponseEntity.ok().build();
    }
}
