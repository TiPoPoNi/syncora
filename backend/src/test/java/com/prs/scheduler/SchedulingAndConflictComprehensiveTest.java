package com.prs.scheduler;

import com.prs.dto.TaskAssignmentDto;
import com.prs.entity.*;
import com.prs.graph.DependencyGraph;
import com.prs.graph.TaskNode;
import com.prs.graph.TopologicalSorter;
import com.prs.optimization.CandidateEvaluator;
import com.prs.optimization.OptimizationCandidate;
import com.prs.repository.ProjectRepository;
import com.prs.repository.TaskAssignmentRepository;
import com.prs.repository.TaskRepository;
import com.prs.repository.WorkerRepository;
import com.prs.service.TaskAssignmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Scheduling Constraints, Capacity Conflict Severity & Concurrency Locking Tests")
public class SchedulingAndConflictComprehensiveTest {

    @Autowired private SchedulingEngine schedulingEngine;
    @Autowired private ConflictDetector conflictDetector;
    @Autowired private WorkingDayCalculator workingDayCalculator;
    @Autowired private CandidateEvaluator candidateEvaluator;
    @Autowired private TaskAssignmentService taskAssignmentService;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private WorkerRepository workerRepository;
    @Autowired private TaskAssignmentRepository assignmentRepository;

    @Test
    @DisplayName("Dependency types START_TO_START & FINISH_TO_FINISH and infeasible deadlines detected")
    void dependencyTypesAndInfeasibilityDetection() {
        Project p = new Project();
        p.setId(1L);
        p.setStartDate(LocalDate.of(2026, 11, 2)); // Monday
        p.setDeadline(LocalDate.of(2026, 11, 4)); // Tight 3-day deadline

        Task t1 = new Task(); t1.setId(10L); t1.setName("Design"); t1.setEstimatedDuration(3); t1.setPriority(Priority.HIGH);
        Task t2 = new Task(); t2.setId(11L); t2.setName("Docs"); t2.setEstimatedDuration(3); t2.setPriority(Priority.MEDIUM);
        Task t3 = new Task(); t3.setId(12L); t3.setName("Release"); t3.setEstimatedDuration(2); t3.setPriority(Priority.CRITICAL);
        t3.setDeadline(LocalDate.of(2026, 11, 3));

        TaskDependency ss = new TaskDependency();
        ss.setPredecessorTask(t1); ss.setSuccessorTask(t2); ss.setDependencyType(DependencyType.START_TO_START);

        TaskDependency fs = new TaskDependency();
        fs.setPredecessorTask(t1); fs.setSuccessorTask(t3); fs.setDependencyType(DependencyType.FINISH_TO_START);

        schedulingEngine.calculateSchedule(p, List.of(t1, t2, t3), List.of(ss, fs));

        assertEquals(t1.getPlannedStartDate(), t2.getPlannedStartDate());
        assertTrue(t3.getPlannedStartDate().isAfter(t1.getPlannedFinishDate()));

        List<String> reasons = schedulingEngine.evaluateFeasibilityReasons(p, List.of(t1, t2, t3));
        assertThat(reasons).isNotEmpty();
        assertThat(reasons.get(0)).contains("Infeasible project deadline");
    }

    @Test
    @DisplayName("Priority-aware TopologicalSorter ranks CRITICAL peer tasks ahead of LOW peer tasks")
    void priorityAwareTopologicalOrdering() {
        Task low = new Task(); low.setId(1L); low.setName("Low"); low.setPriority(Priority.LOW);
        Task critical = new Task(); critical.setId(2L); critical.setName("Critical"); critical.setPriority(Priority.CRITICAL);

        DependencyGraph graph = new DependencyGraph();
        graph.buildGraph(List.of(low, critical), List.of());

        List<TaskNode> sorted = new TopologicalSorter().sort(graph);
        assertEquals(2L, sorted.get(0).getTask().getId());
        assertEquals(1L, sorted.get(1).getTask().getId());
    }

    @Test
    @DisplayName("ConflictDetector distinguishes balanced split load (<=100%) vs over-capacity (>100%), UNAVAILABLE workers, and dependency/deadline conflicts")
    void capacitySeverityAndComprehensiveConflictChecks() {
        Worker alice = new Worker(); alice.setId(1L); alice.setName("Alice"); alice.setStatus(WorkerStatus.AVAILABLE);
        Worker bob = new Worker(); bob.setId(2L); bob.setName("Bob"); bob.setStatus(WorkerStatus.UNAVAILABLE);

        Task t1 = new Task(); t1.setId(1L); t1.setName("API"); t1.setPriority(Priority.CRITICAL);
        t1.setPlannedStartDate(LocalDate.of(2026, 11, 2));
        t1.setPlannedFinishDate(LocalDate.of(2026, 11, 6));
        t1.setDeadline(LocalDate.of(2026, 11, 4)); // Deadline breach

        Task t2 = new Task(); t2.setId(2L); t2.setName("UI"); t2.setPriority(Priority.HIGH);
        t2.setPlannedStartDate(LocalDate.of(2026, 11, 3));
        t2.setPlannedFinishDate(LocalDate.of(2026, 11, 5));

        TaskAssignment a1 = new TaskAssignment(); a1.setId(1L); a1.setTask(t1); a1.setWorker(alice); a1.setAllocationPercentage(50);
        TaskAssignment a2 = new TaskAssignment(); a2.setId(2L); a2.setTask(t2); a2.setWorker(alice); a2.setAllocationPercentage(50);

        // 50% + 50% = 100% -> valid split allocation, zero overlap conflict
        assertThat(conflictDetector.detectConflicts(List.of(t1, t2), List.of(a1, a2))).isEmpty();

        // Raise a2 to 75% -> 125% concurrent capacity conflict
        a2.setAllocationPercentage(75);
        List<ResourceConflict> capConflicts = conflictDetector.detectConflicts(List.of(t1, t2), List.of(a1, a2));
        assertThat(capConflicts).hasSize(1);
        assertThat(capConflicts.get(0).getConflictType()).isEqualTo("CAPACITY_EXCEEDED");
        assertThat(capConflicts.get(0).getSeverity()).isEqualTo("CRITICAL");
        assertThat(capConflicts.get(0).getTotalAllocationPercentage()).isEqualTo(125);

        // Unavailable worker & dependency violation checks
        TaskAssignment unavail = new TaskAssignment(); unavail.setId(3L); unavail.setTask(t2); unavail.setWorker(bob);
        TaskDependency dep = new TaskDependency(); dep.setPredecessorTask(t1); dep.setSuccessorTask(t2); dep.setDependencyType(DependencyType.FINISH_TO_START);

        List<ResourceConflict> full = conflictDetector.detectComprehensiveConflicts(
                List.of(t1, t2), List.of(a1, a2, unavail), List.of(dep));
        assertThat(full).extracting(ResourceConflict::getConflictType)
                .contains("CAPACITY_EXCEEDED", "WORKER_UNAVAILABLE", "DEPENDENCY_CONFLICT", "DEADLINE_CONFLICT");

        // Suggest alternative workers skips UNAVAILABLE Bob and busy Alice
        Worker carol = new Worker(); carol.setId(3L); carol.setName("Carol"); carol.setStatus(WorkerStatus.AVAILABLE);
        assertThat(conflictDetector.suggestAlternativeWorkers(t1, List.of(alice, bob, carol), List.of(a1, a2)))
                .extracting(Worker::getName)
                .containsExactly("Carol");
    }

    @Test
    @DisplayName("CandidateEvaluator differentiates MINIMIZE_DEADLINE vs MINIMIZE_DISRUPTION objectives")
    void candidateEvaluatorRespectsSelectedObjective() {
        Project p = new Project(); p.setId(1L); p.setStartDate(LocalDate.of(2026, 11, 2)); p.setDeadline(LocalDate.of(2026, 11, 4));
        Task t1 = new Task(); t1.setId(1L); t1.setName("Core"); t1.setEstimatedDuration(5); t1.setPlannedStartDate(LocalDate.of(2026, 11, 2)); t1.setPlannedFinishDate(LocalDate.of(2026, 11, 6));

        OptimizationCandidate highDisruption = new OptimizationCandidate();
        highDisruption.getProposedWorkerReassignments().put(1L, 9L);
        highDisruption.getProposedTaskStartDates().put(1L, LocalDate.of(2026, 11, 2));

        candidateEvaluator.evaluate(highDisruption, p, List.of(t1), List.of(), List.of(), 1, LocalDate.of(2026, 11, 10), "MINIMIZE_DEADLINE");
        double deadlineScore = highDisruption.getObjectiveScore();

        candidateEvaluator.evaluate(highDisruption, p, List.of(t1), List.of(), List.of(), 1, LocalDate.of(2026, 11, 10), "MINIMIZE_DISRUPTION");
        double disruptionScore = highDisruption.getObjectiveScore();

        assertThat(deadlineScore).isNotEqualTo(disruptionScore);
    }

    @Test
    @DisplayName("Concurrent assignment protection blocks over-allocation race on same worker under pessimistic locking")
    void concurrentOverAllocationProtectedByLocking() throws Exception {
        Project project = projectRepository.findAll().stream().findFirst().orElseThrow();
        Worker worker = workerRepository.findAll().stream()
                .filter(w -> w.getStatus() == WorkerStatus.AVAILABLE
                        && w.getOrganization() != null
                        && project.getOrganization() != null
                        && w.getOrganization().getId().equals(project.getOrganization().getId()))
                .findFirst()
                .orElseThrow();

        Task tA = new Task();
        tA.setProject(project);
        tA.setName("Concurrent Lock A " + System.currentTimeMillis());
        tA.setEstimatedDuration(3);
        tA.setPlannedStartDate(LocalDate.of(2027, 3, 1));
        tA.setPlannedFinishDate(LocalDate.of(2027, 3, 3));
        tA.setPriority(Priority.HIGH);
        tA.setStatus(TaskStatus.TODO);
        tA = taskRepository.save(tA);

        Task tB = new Task();
        tB.setProject(project);
        tB.setName("Concurrent Lock B " + System.currentTimeMillis());
        tB.setEstimatedDuration(3);
        tB.setPlannedStartDate(LocalDate.of(2027, 3, 2));
        tB.setPlannedFinishDate(LocalDate.of(2027, 3, 4));
        tB.setPriority(Priority.HIGH);
        tB.setStatus(TaskStatus.TODO);
        tB = taskRepository.save(tB);

        TaskAssignmentDto dtoA = new TaskAssignmentDto();
        dtoA.setAssignmentType(AssignmentType.WORKER);
        dtoA.setWorkerId(worker.getId());
        dtoA.setAllocationPercentage(100);

        TaskAssignmentDto dtoB = new TaskAssignmentDto();
        dtoB.setAssignmentType(AssignmentType.WORKER);
        dtoB.setWorkerId(worker.getId());
        dtoB.setAllocationPercentage(100);

        final Long taskAId = tA.getId();
        final Long taskBId = tB.getId();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch gate = new CountDownLatch(1);
        Future<Boolean> f1 = pool.submit(() -> {
            gate.await(5, TimeUnit.SECONDS);
            taskAssignmentService.addAssignment(taskAId, dtoA);
            return true;
        });
        Future<Boolean> f2 = pool.submit(() -> {
            gate.await(5, TimeUnit.SECONDS);
            taskAssignmentService.addAssignment(taskBId, dtoB);
            return true;
        });
        gate.countDown();

        int successes = 0;
        int rejections = 0;
        for (Future<Boolean> f : List.of(f1, f2)) {
            try {
                if (Boolean.TRUE.equals(f.get(15, TimeUnit.SECONDS))) successes++;
            } catch (ExecutionException ex) {
                if (ex.getCause() instanceof IllegalStateException) rejections++;
            }
        }
        pool.shutdownNow();

        assertEquals(1, successes, "Exactly one 100% booking should succeed");
        assertEquals(1, rejections, "Concurrent overlapping 100% booking must be rejected");

        // Cleanup temporary concurrent test entities
        assignmentRepository.deleteAll(assignmentRepository.findByTaskId(taskAId));
        assignmentRepository.deleteAll(assignmentRepository.findByTaskId(taskBId));
        taskRepository.deleteById(taskAId);
        taskRepository.deleteById(taskBId);
    }
}
