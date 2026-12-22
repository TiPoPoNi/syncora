package com.prs.scheduler;

import com.prs.entity.DependencyType;
import com.prs.entity.Project;
import com.prs.entity.Task;
import com.prs.entity.TaskDependency;
import com.prs.graph.DependencyGraph;
import com.prs.graph.TaskNode;
import com.prs.graph.TopologicalSorter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SchedulingEngine {

    private final WorkingDayCalculator workingDayCalculator;

    public void calculateSchedule(Project project, List<Task> tasks, List<TaskDependency> dependencies) {
        calculateSchedule(project, tasks, dependencies, WorkCalendarConfig.defaultWorkWeek());
    }

    public void calculateSchedule(
            Project project,
            List<Task> tasks,
            List<TaskDependency> dependencies,
            WorkCalendarConfig calendarConfig) {

        WorkCalendarConfig config = calendarConfig != null ? calendarConfig : WorkCalendarConfig.defaultWorkWeek();

        DependencyGraph graph = new DependencyGraph();
        graph.buildGraph(tasks, dependencies);

        if (graph.hasCycle()) {
            throw new IllegalStateException("Cannot schedule tasks: Circular dependency detected in the project.");
        }

        TopologicalSorter sorter = new TopologicalSorter();
        List<TaskNode> sortedNodes = sorter.sort(graph);

        Map<String, DependencyType> edgeTypes = new HashMap<>();
        if (dependencies != null) {
            for (TaskDependency dep : dependencies) {
                if (dep.getPredecessorTask() != null && dep.getSuccessorTask() != null
                        && dep.getPredecessorTask().getId() != null && dep.getSuccessorTask().getId() != null) {
                    edgeTypes.put(
                            dep.getPredecessorTask().getId() + "->" + dep.getSuccessorTask().getId(),
                            dep.getDependencyType() != null ? dep.getDependencyType() : DependencyType.FINISH_TO_START
                    );
                }
            }
        }

        LocalDate projectStart = workingDayCalculator.getEffectiveStartDate(
                project.getStartDate() != null ? project.getStartDate() : LocalDate.now(config.getTimeZone()), config);

        for (TaskNode node : sortedNodes) {
            Task task = node.getTask();
            int duration = task.getEstimatedDuration() != null
                    ? Math.max(0, task.getEstimatedDuration())
                    : 1;

            LocalDate earliestStart = projectStart;
            if (task.getStartDate() != null && task.getStartDate().isAfter(earliestStart)) {
                earliestStart = task.getStartDate();
            }

            // Enforce all dependency constraint modes across incoming edges
            for (TaskNode predecessor : node.getPredecessors()) {
                Task predTask = predecessor.getTask();
                LocalDate predStart = predTask.getPlannedStartDate();
                LocalDate predFinish = predTask.getPlannedFinishDate();
                if (predStart == null || predFinish == null) {
                    continue;
                }

                DependencyType type = edgeTypes.getOrDefault(
                        predTask.getId() + "->" + task.getId(),
                        DependencyType.FINISH_TO_START
                );

                LocalDate requiredStart = switch (type) {
                    case FINISH_TO_START -> workingDayCalculator.getNextWorkingDay(predFinish, config);
                    case START_TO_START -> predStart;
                    case FINISH_TO_FINISH -> subtractWorkingDaysForStart(predFinish, duration, config);
                    case START_TO_FINISH -> subtractWorkingDaysForStart(predStart, duration, config);
                };

                if (requiredStart.isAfter(earliestStart)) {
                    earliestStart = requiredStart;
                }
            }

            if (!workingDayCalculator.isWorkingDay(earliestStart, config)) {
                earliestStart = workingDayCalculator.getNextWorkingDay(earliestStart, config);
            }

            task.setPlannedStartDate(earliestStart);
            LocalDate finishDate = workingDayCalculator.calculateFinishDate(earliestStart, duration, config);
            task.setPlannedFinishDate(finishDate);
        }

        LocalDate projectCompletion = projectStart;
        for (Task task : tasks) {
            if (task.getPlannedFinishDate() != null && task.getPlannedFinishDate().isAfter(projectCompletion)) {
                projectCompletion = task.getPlannedFinishDate();
            }
        }
        project.setExpectedCompletionDate(projectCompletion);
    }

    /**
     * Evaluates whether calculated dates violate project or task-level deadline constraints.
     */
    public List<String> evaluateFeasibilityReasons(Project project, List<Task> tasks) {
        List<String> reasons = new ArrayList<>();
        if (project != null && project.getDeadline() != null && project.getExpectedCompletionDate() != null
                && project.getExpectedCompletionDate().isAfter(project.getDeadline())) {
            int delayDays = workingDayCalculator.calculateWorkingDaysBetween(
                    project.getDeadline(), project.getExpectedCompletionDate());
            reasons.add("Infeasible project deadline: projected completion ("
                    + project.getExpectedCompletionDate() + ") exceeds project deadline ("
                    + project.getDeadline() + ") by " + delayDays + " working day(s).");
        }
        if (tasks != null) {
            for (Task t : tasks) {
                if (t.getDeadline() != null && t.getPlannedFinishDate() != null
                        && t.getPlannedFinishDate().isAfter(t.getDeadline())) {
                    reasons.add("Task '" + t.getName() + "' planned finish ("
                            + t.getPlannedFinishDate() + ") exceeds its hard deadline ("
                            + t.getDeadline() + ").");
                }
            }
        }
        return reasons;
    }

    private LocalDate subtractWorkingDaysForStart(LocalDate targetFinish, int duration, WorkCalendarConfig config) {
        LocalDate cursor = targetFinish;
        while (!workingDayCalculator.isWorkingDay(cursor, config)) {
            cursor = cursor.minusDays(1);
        }
        int remaining = Math.max(0, duration - 1);
        while (remaining > 0) {
            cursor = cursor.minusDays(1);
            if (workingDayCalculator.isWorkingDay(cursor, config)) {
                remaining--;
            }
        }
        return cursor;
    }
}
