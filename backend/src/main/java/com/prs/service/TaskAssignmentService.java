package com.prs.service;

import com.prs.dto.TaskAssignmentDto;
import com.prs.entity.AssignmentType;
import com.prs.entity.Task;
import com.prs.entity.TaskAssignment;
import com.prs.entity.Vendor;
import com.prs.entity.Worker;
import com.prs.entity.WorkerStatus;
import com.prs.repository.TaskAssignmentRepository;
import com.prs.repository.TaskRepository;
import com.prs.repository.VendorRepository;
import com.prs.repository.WorkerRepository;
import com.prs.scheduler.ConflictDetector;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TaskAssignmentService {

    private final TaskAssignmentRepository assignmentRepository;
    private final TaskRepository taskRepository;
    private final WorkerRepository workerRepository;
    private final VendorRepository vendorRepository;
    private final NotificationService notificationService;
    private final ConflictDetector conflictDetector;

    @Transactional(readOnly = true)
    public List<TaskAssignmentDto> getAssignments(Long taskId) {
        return assignmentRepository.findByTaskId(taskId).stream()
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @Transactional
    public TaskAssignmentDto addAssignment(Long taskId, TaskAssignmentDto dto) {
        Task task = taskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Task not found"));

        int requestedPct = dto.getAllocationPercentage() != null ? dto.getAllocationPercentage() : 100;
        if (requestedPct < 1 || requestedPct > 100) {
            throw new IllegalArgumentException("Allocation percentage must be between 1% and 100%.");
        }

        TaskAssignment assignment = new TaskAssignment();
        assignment.setTask(task);
        assignment.setAssignmentType(dto.getAssignmentType());
        assignment.setAllocationPercentage(requestedPct);

        if (dto.getAssignmentType() == AssignmentType.WORKER) {
            if (dto.getWorkerId() == null) throw new IllegalArgumentException("Worker ID is required");

            // Acquire pessimistic row lock on worker to serialize concurrent allocation checks
            Worker worker = workerRepository.findByIdForUpdate(dto.getWorkerId())
                    .orElseThrow(() -> new IllegalArgumentException("Worker not found"));

            if (task.getProject() != null && task.getProject().getOrganization() != null
                    && worker.getOrganization() != null
                    && !worker.getOrganization().getId().equals(task.getProject().getOrganization().getId())) {
                throw new IllegalArgumentException("Cannot assign worker belonging to another organization.");
            }

            if (worker.getStatus() == WorkerStatus.UNAVAILABLE) {
                throw new IllegalArgumentException("Cannot assign worker '" + worker.getName() + "' because they are currently UNAVAILABLE.");
            }

            List<TaskAssignment> existingForWorker = assignmentRepository.findByWorkerIdWithRelations(worker.getId());
            int overlappingPct = conflictDetector.computeOverlappingAllocation(task, existingForWorker, task.getId());
            if (overlappingPct + requestedPct > 100 && !Boolean.TRUE.equals(dto.getAllowOverAllocation())) {
                throw new IllegalStateException(String.format(
                        "Capacity conflict: Worker '%s' is already allocated %d%% during overlapping dates for task '%s' (requested +%d%% = %d%% > 100%%). Reduce allocation percentage, reassign, or explicitly enable allowOverAllocation.",
                        worker.getName(), overlappingPct, task.getName(), requestedPct, overlappingPct + requestedPct));
            }

            assignment.setWorker(worker);

            if (worker.getUser() != null) {
                notificationService.sendNotification(
                        worker.getUser(),
                        com.prs.entity.NotificationEventType.TASK_ASSIGNMENT,
                        "New Task Assignment: " + task.getName(),
                        String.format("You have been assigned to task '%s' in project '%s'.",
                                task.getName(), task.getProject().getName()),
                        task.getProject().getId(),
                        task.getId()
                );
            }
        } else if (dto.getAssignmentType() == AssignmentType.VENDOR) {
            if (dto.getVendorId() == null) throw new IllegalArgumentException("Vendor ID is required");
            Vendor vendor = vendorRepository.findByIdForUpdate(dto.getVendorId())
                    .orElseThrow(() -> new IllegalArgumentException("Vendor not found"));

            if (task.getProject() != null && task.getProject().getOrganization() != null
                    && vendor.getOrganization() != null
                    && !vendor.getOrganization().getId().equals(task.getProject().getOrganization().getId())) {
                throw new IllegalArgumentException("Cannot assign vendor belonging to another organization.");
            }

            assignment.setVendor(vendor);
        } else {
            throw new IllegalArgumentException("Invalid assignment type");
        }

        return mapToDto(assignmentRepository.save(assignment));
    }

    @Transactional
    public void removeAssignment(Long assignmentId) {
        assignmentRepository.deleteById(assignmentId);
    }

    private TaskAssignmentDto mapToDto(TaskAssignment entity) {
        TaskAssignmentDto dto = new TaskAssignmentDto();
        dto.setId(entity.getId());
        dto.setTaskId(entity.getTask().getId());
        dto.setTaskName(entity.getTask().getName());
        dto.setAssignmentType(entity.getAssignmentType());
        dto.setAllocationPercentage(entity.getAllocationPercentage());
        dto.setStatus(entity.getStatus());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());

        if (entity.getWorker() != null) {
            dto.setWorkerId(entity.getWorker().getId());
            dto.setWorkerName(entity.getWorker().getName());
        }
        if (entity.getVendor() != null) {
            dto.setVendorId(entity.getVendor().getId());
            dto.setVendorName(entity.getVendor().getName());
        }

        return dto;
    }
}
