package com.prs.scheduler;

import com.prs.entity.*;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/**
 * Deterministic resource, capacity, dependency, and deadline conflict detector.
 * Keys all entity comparisons by stable numeric IDs (taskId, workerId, projectId)
 * so duplicate task names across or within projects never collide or hide overlaps.
 */
@Service
public class ConflictDetector {

    public List<ResourceConflict> detectConflicts(List<Task> allTasks, List<TaskAssignment> allAssignments) {
        return detectConflicts(allTasks, allAssignments, WorkCalendarConfig.defaultWorkWeek());
    }

    public List<ResourceConflict> detectConflicts(
            List<Task> allTasks,
            List<TaskAssignment> allAssignments,
            WorkCalendarConfig calendarConfig) {

        List<ResourceConflict> conflicts = new ArrayList<>();
        if (allAssignments == null || allAssignments.isEmpty()) {
            return conflicts;
        }

        WorkCalendarConfig config = calendarConfig != null ? calendarConfig : WorkCalendarConfig.defaultWorkWeek();
        Set<String> seenKeys = new HashSet<>();

        // 1. Group worker assignments by worker ID & flag unavailable worker allocations
        Map<Long, List<TaskAssignment>> workerAssignments = new LinkedHashMap<>();
        for (TaskAssignment assignment : allAssignments) {
            if (assignment.getAssignmentType() == AssignmentType.VENDOR
                    || assignment.getWorker() == null
                    || assignment.getTask() == null) {
                continue; // Vendor substitutions do not consume internal worker capacity
            }

            Worker worker = assignment.getWorker();
            Task task = assignment.getTask();
            if (isInactiveTask(task)) {
                continue;
            }

            if (worker.getStatus() == WorkerStatus.UNAVAILABLE) {
                LocalDate start = task.getPlannedStartDate() != null ? task.getPlannedStartDate() : LocalDate.now();
                LocalDate finish = task.getPlannedFinishDate() != null ? task.getPlannedFinishDate() : start;
                String dedupKey = "UNAVAIL:" + worker.getId() + ":" + safeId(task.getId(), System.identityHashCode(task));
                if (seenKeys.add(dedupKey)) {
                    conflicts.add(ResourceConflict.builder()
                            .resource(worker.getName())
                            .workerId(worker.getId())
                            .conflictingTask1(task.getName())
                            .taskId1(task.getId())
                            .projectId1(task.getProject() != null ? task.getProject().getId() : null)
                            .conflictingTask2("Worker Status: UNAVAILABLE")
                            .overlapStart(start)
                            .overlapEnd(finish)
                            .conflictType("WORKER_UNAVAILABLE")
                            .severity("HIGH")
                            .totalAllocationPercentage(defaultPct(assignment))
                            .overlapHoursPerDay(round2((defaultPct(assignment) / 100.0) * getDailyCapacityHours(worker, config)))
                            .recommendation("Reassign '" + task.getName() + "' (Task #" + task.getId() + ") to an AVAILABLE team member or active vendor.")
                            .build());
                }
            }

            Long workerKey = safeId(worker.getId(), System.identityHashCode(worker));
            workerAssignments.computeIfAbsent(workerKey, k -> new ArrayList<>()).add(assignment);
        }

        // 2. Pairwise overlapping task assignments keyed by stable task IDs
        for (Map.Entry<Long, List<TaskAssignment>> entry : workerAssignments.entrySet()) {
            List<TaskAssignment> assignments = entry.getValue();
            assignments.sort(Comparator
                    .comparing((TaskAssignment a) -> a.getTask().getPlannedStartDate() != null
                            ? a.getTask().getPlannedStartDate() : LocalDate.MAX)
                    .thenComparingLong(a -> safeId(a.getTask().getId(), 0)));

            for (int i = 0; i < assignments.size(); i++) {
                TaskAssignment a1 = assignments.get(i);
                Task t1 = a1.getTask();
                if (isInactiveTask(t1)) continue;

                for (int j = i + 1; j < assignments.size(); j++) {
                    TaskAssignment a2 = assignments.get(j);
                    Task t2 = a2.getTask();
                    if (isInactiveTask(t2)) continue;

                    long id1 = safeId(t1.getId(), System.identityHashCode(t1));
                    long id2 = safeId(t2.getId(), System.identityHashCode(t2));
                    if (id1 == id2) {
                        continue; // Guard against duplicate assignment rows on same task
                    }

                    if (t1.getPlannedStartDate() == null || t1.getPlannedFinishDate() == null
                            || t2.getPlannedStartDate() == null || t2.getPlannedFinishDate() == null) {
                        continue;
                    }

                    if (!t1.getPlannedStartDate().isAfter(t2.getPlannedFinishDate())
                            && !t2.getPlannedStartDate().isAfter(t1.getPlannedFinishDate())) {

                        LocalDate overlapStart = t1.getPlannedStartDate().isAfter(t2.getPlannedStartDate())
                                ? t1.getPlannedStartDate() : t2.getPlannedStartDate();
                        LocalDate overlapEnd = t1.getPlannedFinishDate().isBefore(t2.getPlannedFinishDate())
                                ? t1.getPlannedFinishDate() : t2.getPlannedFinishDate();

                        // If overlap window contains zero working days (only weekends/holidays), no active work overlap
                        if (!containsWorkingDay(overlapStart, overlapEnd, config)) {
                            continue;
                        }

                        int pct1 = defaultPct(a1);
                        int pct2 = defaultPct(a2);
                        int combinedPct = pct1 + pct2;
                        if (combinedPct <= 100) {
                            continue; // Valid split/partial allocation within 100% worker capacity
                        }

                        Worker worker = a1.getWorker();
                        double dailyCap = getDailyCapacityHours(worker, config);
                        double overlapHours = round2((combinedPct / 100.0) * dailyCap);

                        long loId = Math.min(id1, id2);
                        long hiId = Math.max(id1, id2);
                        String dedupKey = "OVERLAP:" + entry.getKey() + ":" + loId + ":" + hiId;
                        if (!seenKeys.add(dedupKey)) {
                            continue;
                        }

                        String conflictType = (pct1 < 100 || pct2 < 100) ? "CAPACITY_EXCEEDED" : "RESOURCE_OVERLAP";
                        String severity = classifyOverlapSeverity(combinedPct, t1, t2);
                        String recommendation = String.format(
                                "Concurrent allocation reaches %d%% (%.1fh/%.0fh). Reassign Task #%d ('%s') or shift its start past %s.",
                                combinedPct, overlapHours, dailyCap, t2.getId(), t2.getName(), overlapEnd.plusDays(1));

                        conflicts.add(ResourceConflict.builder()
                                .resource(worker.getName())
                                .workerId(worker.getId())
                                .conflictingTask1(t1.getName())
                                .taskId1(t1.getId())
                                .projectId1(t1.getProject() != null ? t1.getProject().getId() : null)
                                .conflictingTask2(t2.getName())
                                .taskId2(t2.getId())
                                .projectId2(t2.getProject() != null ? t2.getProject().getId() : null)
                                .overlapStart(overlapStart)
                                .overlapEnd(overlapEnd)
                                .conflictType(conflictType)
                                .severity(severity)
                                .totalAllocationPercentage(combinedPct)
                                .overlapHoursPerDay(overlapHours)
                                .recommendation(recommendation)
                                .build());
                    }
                }
            }
        }

        return conflicts;
    }

    public List<ResourceConflict> detectComprehensiveConflicts(
            List<Task> tasks,
            List<TaskAssignment> assignments,
            List<TaskDependency> dependencies) {
        return detectComprehensiveConflicts(tasks, assignments, dependencies, WorkCalendarConfig.defaultWorkWeek());
    }

    /**
     * Extended conflict detection adding dependency timing conflicts and task deadline breaches
     * keyed by task IDs so identical task names never hide violations.
     */
    public List<ResourceConflict> detectComprehensiveConflicts(
            List<Task> tasks,
            List<TaskAssignment> assignments,
            List<TaskDependency> dependencies,
            WorkCalendarConfig calendarConfig) {

        List<ResourceConflict> conflicts = new ArrayList<>(detectConflicts(tasks, assignments, calendarConfig));

        if (dependencies != null) {
            for (TaskDependency dep : dependencies) {
                Task pred = dep.getPredecessorTask();
                Task succ = dep.getSuccessorTask();
                if (pred == null || succ == null || isInactiveTask(succ)) continue;
                if (pred.getPlannedFinishDate() == null || succ.getPlannedStartDate() == null) continue;

                DependencyType type = dep.getDependencyType() != null ? dep.getDependencyType() : DependencyType.FINISH_TO_START;
                boolean violated = switch (type) {
                    case FINISH_TO_START -> !succ.getPlannedStartDate().isAfter(pred.getPlannedFinishDate());
                    case START_TO_START -> pred.getPlannedStartDate() != null
                            && succ.getPlannedStartDate().isBefore(pred.getPlannedStartDate());
                    case FINISH_TO_FINISH -> succ.getPlannedFinishDate() != null
                            && succ.getPlannedFinishDate().isBefore(pred.getPlannedFinishDate());
                    case START_TO_FINISH -> pred.getPlannedStartDate() != null && succ.getPlannedFinishDate() != null
                            && succ.getPlannedFinishDate().isBefore(pred.getPlannedStartDate());
                };

                if (violated) {
                    conflicts.add(ResourceConflict.builder()
                            .resource("Dependency (" + type.name() + ")")
                            .conflictingTask1(pred.getName())
                            .taskId1(pred.getId())
                            .projectId1(pred.getProject() != null ? pred.getProject().getId() : null)
                            .conflictingTask2(succ.getName())
                            .taskId2(succ.getId())
                            .projectId2(succ.getProject() != null ? succ.getProject().getId() : null)
                            .overlapStart(succ.getPlannedStartDate())
                            .overlapEnd(pred.getPlannedFinishDate())
                            .conflictType("DEPENDENCY_CONFLICT")
                            .severity("HIGH")
                            .totalAllocationPercentage(100)
                            .recommendation("Recalculate schedule or move Task #" + succ.getId()
                                    + " ('" + succ.getName() + "') after predecessor Task #" + pred.getId() + ".")
                            .build());
                }
            }
        }

        if (tasks != null) {
            for (Task t : tasks) {
                if (!isInactiveTask(t) && t.getDeadline() != null
                        && t.getPlannedFinishDate() != null && t.getPlannedFinishDate().isAfter(t.getDeadline())) {
                    String severity = t.getPriority() == Priority.CRITICAL ? "CRITICAL" : "HIGH";
                    conflicts.add(ResourceConflict.builder()
                            .resource("Deadline Constraint")
                            .conflictingTask1(t.getName())
                            .taskId1(t.getId())
                            .projectId1(t.getProject() != null ? t.getProject().getId() : null)
                            .conflictingTask2("Target Deadline (" + t.getDeadline() + ")")
                            .overlapStart(t.getDeadline())
                            .overlapEnd(t.getPlannedFinishDate())
                            .conflictType("DEADLINE_CONFLICT")
                            .severity(severity)
                            .totalAllocationPercentage(100)
                            .recommendation("Compress duration of Task #" + t.getId()
                                    + ", reassign, or extend deadline past " + t.getPlannedFinishDate() + ".")
                            .build());
                }
            }
        }

        return conflicts;
    }

    public List<Worker> suggestAlternativeWorkers(
            Task targetTask,
            List<Worker> candidateWorkers,
            List<TaskAssignment> allAssignments) {
        if (targetTask == null || candidateWorkers == null) {
            return List.of();
        }
        Map<Long, List<TaskAssignment>> byWorker = new HashMap<>();
        if (allAssignments != null) {
            for (TaskAssignment a : allAssignments) {
                if (a.getWorker() != null && a.getWorker().getId() != null) {
                    byWorker.computeIfAbsent(a.getWorker().getId(), k -> new ArrayList<>()).add(a);
                }
            }
        }

        List<Worker> available = new ArrayList<>();
        for (Worker w : candidateWorkers) {
            if (w.getStatus() == WorkerStatus.UNAVAILABLE) continue;
            int overlappingPct = computeOverlappingAllocation(targetTask, byWorker.getOrDefault(w.getId(), List.of()), null);
            if (overlappingPct <= 0) {
                available.add(w);
            }
        }
        available.sort(Comparator.comparingInt(w -> byWorker.getOrDefault(w.getId(), List.of()).size()));
        return available;
    }

    public int computeOverlappingAllocation(Task targetTask, List<TaskAssignment> existingAssignments, Long excludeTaskId) {
        if (targetTask == null || targetTask.getPlannedStartDate() == null || targetTask.getPlannedFinishDate() == null) {
            return 0;
        }
        int totalPct = 0;
        for (TaskAssignment a : existingAssignments) {
            Task other = a.getTask();
            if (other == null || isInactiveTask(other)) continue;
            if (excludeTaskId != null && Objects.equals(other.getId(), excludeTaskId)) continue;
            if (other.getPlannedStartDate() == null || other.getPlannedFinishDate() == null) continue;

            if (!targetTask.getPlannedStartDate().isAfter(other.getPlannedFinishDate())
                    && !other.getPlannedStartDate().isAfter(targetTask.getPlannedFinishDate())) {
                totalPct += defaultPct(a);
            }
        }
        return totalPct;
    }

    private boolean isInactiveTask(Task task) {
        return task.getStatus() == TaskStatus.COMPLETED;
    }

    private boolean containsWorkingDay(LocalDate start, LocalDate end, WorkCalendarConfig config) {
        if (start == null || end == null || end.isBefore(start)) {
            return false;
        }
        LocalDate cur = start;
        while (!cur.isAfter(end)) {
            if (config.isWorkingDay(cur)) {
                return true;
            }
            cur = cur.plusDays(1);
        }
        return false;
    }

    private double getDailyCapacityHours(Worker worker, WorkCalendarConfig config) {
        if (worker != null && worker.getDailyCapacity() != null && worker.getDailyCapacity() > 0) {
            return worker.getDailyCapacity();
        }
        return config.getDailyWorkingHours() > 0 ? config.getDailyWorkingHours() : 8;
    }

    private long safeId(Long id, int fallbackIdentityHash) {
        return id != null ? id : -Math.abs((long) fallbackIdentityHash);
    }

    private double round2(double val) {
        return Math.round(val * 100.0) / 100.0;
    }

    private String classifyOverlapSeverity(int combinedPct, Task t1, Task t2) {
        if (combinedPct >= 200 || t1.getPriority() == Priority.CRITICAL || t2.getPriority() == Priority.CRITICAL) {
            return "CRITICAL";
        }
        if (combinedPct >= 150 || t1.getPriority() == Priority.HIGH || t2.getPriority() == Priority.HIGH) {
            return "HIGH";
        }
        return "MEDIUM";
    }

    private int defaultPct(TaskAssignment a) {
        return (a.getAllocationPercentage() != null && a.getAllocationPercentage() > 0)
                ? a.getAllocationPercentage() : 100;
    }
}
