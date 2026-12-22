package com.prs.cpm;

import com.prs.entity.DependencyType;
import com.prs.entity.Task;
import com.prs.entity.TaskDependency;
import com.prs.graph.DependencyGraph;
import com.prs.graph.TaskNode;
import com.prs.graph.TopologicalSorter;
import com.prs.scheduler.WorkCalendarConfig;
import com.prs.scheduler.WorkingDayCalculator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CriticalPathService {

    private final WorkingDayCalculator workingDayCalculator;

    public CriticalPathResult calculate(LocalDate projectStartDate, List<Task> tasks, List<TaskDependency> dependencies) {
        return calculate(projectStartDate, tasks, dependencies, WorkCalendarConfig.defaultWorkWeek());
    }

    public CriticalPathResult calculate(
            LocalDate projectStartDate,
            List<Task> tasks,
            List<TaskDependency> dependencies,
            WorkCalendarConfig calendarConfig) {

        WorkCalendarConfig config = calendarConfig != null ? calendarConfig : WorkCalendarConfig.defaultWorkWeek();
        LocalDate effectiveStart = workingDayCalculator.getEffectiveStartDate(
                projectStartDate != null ? projectStartDate : LocalDate.now(config.getTimeZone()), config);

        if (tasks == null || tasks.isEmpty()) {
            return CriticalPathResult.builder()
                    .minimumDurationWorkingDays(0)
                    .projectStartDate(effectiveStart)
                    .earliestProjectedCompletion(effectiveStart)
                    .taskResults(Collections.emptyList())
                    .criticalTaskIds(Collections.emptySet())
                    .representativeCriticalPath(Collections.emptyList())
                    .allCriticalPaths(Collections.emptyList())
                    .criticalTaskNames(Collections.emptyList())
                    .build();
        }

        // Build dependency graph and validate cycles
        DependencyGraph graph = new DependencyGraph();
        graph.buildGraph(tasks, dependencies);

        if (graph.hasCycle()) {
            throw new IllegalStateException("Cannot calculate critical path: Circular dependency detected in the project.");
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

        Map<Long, Integer> durations = new HashMap<>();
        Map<Long, Integer> earlyStart = new HashMap<>();
        Map<Long, Integer> earlyFinish = new HashMap<>();
        Map<Long, Integer> lateStart = new HashMap<>();
        Map<Long, Integer> lateFinish = new HashMap<>();

        for (Task task : tasks) {
            Integer est = task.getEstimatedDuration();
            if (est != null && est < 0) {
                throw new IllegalArgumentException("Task estimatedDuration cannot be negative: " + est);
            }
            // Explicit duration 0 is treated as a zero-duration milestone; null defaults to 1 working day.
            int d = (est != null) ? est : 1;
            durations.put(task.getId(), d);
        }

        // 1. Forward Pass respecting all 4 dependency modes
        for (TaskNode node : sortedNodes) {
            long taskId = node.getTask().getId();
            int duration = durations.get(taskId);
            int es = 0;

            for (TaskNode pred : node.getPredecessors()) {
                long predId = pred.getTask().getId();
                int predEs = earlyStart.getOrDefault(predId, 0);
                int predEf = earlyFinish.getOrDefault(predId, 0);
                DependencyType type = edgeTypes.getOrDefault(predId + "->" + taskId, DependencyType.FINISH_TO_START);

                int requiredEs = switch (type) {
                    case FINISH_TO_START -> predEf;
                    case START_TO_START -> predEs;
                    case FINISH_TO_FINISH -> Math.max(0, predEf - duration);
                    case START_TO_FINISH -> Math.max(0, predEs - duration);
                };
                if (requiredEs > es) {
                    es = requiredEs;
                }
            }

            earlyStart.put(taskId, es);
            earlyFinish.put(taskId, es + duration);
        }

        int projectDuration = 0;
        for (int ef : earlyFinish.values()) {
            if (ef > projectDuration) {
                projectDuration = ef;
            }
        }

        // 2. Backward Pass in reverse topological order
        for (int i = sortedNodes.size() - 1; i >= 0; i--) {
            TaskNode node = sortedNodes.get(i);
            long taskId = node.getTask().getId();
            int duration = durations.get(taskId);
            int lf = projectDuration;

            if (!node.getSuccessors().isEmpty()) {
                lf = Integer.MAX_VALUE;
                for (TaskNode succ : node.getSuccessors()) {
                    long succId = succ.getTask().getId();
                    int succLs = lateStart.get(succId);
                    int succLf = lateFinish.get(succId);
                    DependencyType type = edgeTypes.getOrDefault(taskId + "->" + succId, DependencyType.FINISH_TO_START);

                    int allowedLf = switch (type) {
                        case FINISH_TO_START -> succLs;
                        case START_TO_START -> succLs + duration;
                        case FINISH_TO_FINISH -> succLf;
                        case START_TO_FINISH -> succLf + duration;
                    };
                    if (allowedLf < lf) {
                        lf = allowedLf;
                    }
                }
            }

            lateFinish.put(taskId, lf);
            lateStart.put(taskId, lf - duration);
        }

        // 3. Slack & Critical Tasks
        List<CpmTaskResult> taskResults = new ArrayList<>();
        Set<Long> criticalTaskIds = new TreeSet<>();
        Map<Long, CpmTaskResult> resultMap = new HashMap<>();

        for (Task task : tasks) {
            long taskId = task.getId();
            int es = earlyStart.get(taskId);
            int ef = earlyFinish.get(taskId);
            int ls = lateStart.get(taskId);
            int lf = lateFinish.get(taskId);
            int totalSlack = Math.max(0, ls - es);
            boolean isCritical = (totalSlack == 0);

            if (isCritical) {
                criticalTaskIds.add(taskId);
            }

            int dur = durations.get(taskId);
            LocalDate esDate = (es == 0) ? effectiveStart : workingDayCalculator.addWorkingDays(effectiveStart, es, config);
            LocalDate efDate = workingDayCalculator.calculateFinishDate(esDate, dur, config);

            LocalDate lsDate = (ls == 0) ? effectiveStart : workingDayCalculator.addWorkingDays(effectiveStart, ls, config);
            LocalDate lfDate = workingDayCalculator.calculateFinishDate(lsDate, dur, config);

            TaskNode node = graph.getNodes().get(taskId);
            List<Long> predIds = node != null
                    ? node.getPredecessors().stream().map(p -> p.getTask().getId()).sorted().collect(Collectors.toList())
                    : Collections.emptyList();
            List<Long> succIds = node != null
                    ? node.getSuccessors().stream().map(s -> s.getTask().getId()).sorted().collect(Collectors.toList())
                    : Collections.emptyList();

            CpmTaskResult taskRes = CpmTaskResult.builder()
                    .taskId(taskId)
                    .taskName(task.getName())
                    .duration(dur)
                    .earlyStart(es)
                    .earlyFinish(ef)
                    .lateStart(ls)
                    .lateFinish(lf)
                    .totalSlack(totalSlack)
                    .critical(isCritical)
                    .earlyStartDate(esDate)
                    .earlyFinishDate(efDate)
                    .lateStartDate(lsDate)
                    .lateFinishDate(lfDate)
                    .predecessorTaskIds(predIds)
                    .successorTaskIds(succIds)
                    .build();

            taskResults.add(taskRes);
            resultMap.put(taskId, taskRes);
        }

        // Deterministic topological + ID ordering
        Map<Long, Integer> orderMap = new HashMap<>();
        for (int i = 0; i < sortedNodes.size(); i++) {
            orderMap.put(sortedNodes.get(i).getTask().getId(), i);
        }
        taskResults.sort(Comparator.comparingInt((CpmTaskResult t) -> orderMap.getOrDefault(t.getTaskId(), 0))
                .thenComparingLong(CpmTaskResult::getTaskId));

        // 4. Deterministically extract all critical paths
        List<List<Long>> allCriticalPaths = findCriticalPaths(graph, criticalTaskIds, earlyStart, earlyFinish, edgeTypes, projectDuration);
        List<Long> representativePath = allCriticalPaths.isEmpty() ? Collections.emptyList() : allCriticalPaths.get(0);

        List<String> criticalTaskNames = representativePath.stream()
                .map(id -> resultMap.get(id).getTaskName())
                .collect(Collectors.toList());

        LocalDate projectedCompletion = effectiveStart;
        for (CpmTaskResult tr : taskResults) {
            if (tr.getEarlyFinishDate() != null && tr.getEarlyFinishDate().isAfter(projectedCompletion)) {
                projectedCompletion = tr.getEarlyFinishDate();
            }
        }

        return CriticalPathResult.builder()
                .minimumDurationWorkingDays(projectDuration)
                .projectStartDate(effectiveStart)
                .earliestProjectedCompletion(projectedCompletion)
                .taskResults(taskResults)
                .criticalTaskIds(criticalTaskIds)
                .representativeCriticalPath(representativePath)
                .allCriticalPaths(allCriticalPaths)
                .criticalTaskNames(criticalTaskNames)
                .build();
    }

    private List<List<Long>> findCriticalPaths(
            DependencyGraph graph,
            Set<Long> criticalTaskIds,
            Map<Long, Integer> earlyStart,
            Map<Long, Integer> earlyFinish,
            Map<String, DependencyType> edgeTypes,
            int projectDuration) {

        List<List<Long>> paths = new ArrayList<>();
        if (criticalTaskIds.isEmpty()) return paths;

        List<Long> startTasks = new ArrayList<>();
        for (Long id : criticalTaskIds) {
            if (earlyStart.getOrDefault(id, 0) != 0) {
                continue;
            }
            TaskNode node = graph.getNodes().get(id);
            boolean hasCriticalPred = false;
            if (node != null) {
                for (TaskNode pred : node.getPredecessors()) {
                    if (criticalTaskIds.contains(pred.getTask().getId())) {
                        hasCriticalPred = true;
                        break;
                    }
                }
            }
            if (!hasCriticalPred) {
                startTasks.add(id);
            }
        }
        if (startTasks.isEmpty()) {
            // Fallback for constrained edge types where critical entry has ES > 0
            for (Long id : criticalTaskIds) {
                TaskNode node = graph.getNodes().get(id);
                boolean hasCriticalPred = node != null && node.getPredecessors().stream()
                        .anyMatch(p -> criticalTaskIds.contains(p.getTask().getId()));
                if (!hasCriticalPred) {
                    startTasks.add(id);
                }
            }
        }
        Collections.sort(startTasks);

        for (Long startId : startTasks) {
            List<Long> currentPath = new ArrayList<>();
            dfsCriticalPath(startId, currentPath, paths, graph, criticalTaskIds, earlyStart, earlyFinish, edgeTypes, projectDuration);
        }
        return paths;
    }

    private void dfsCriticalPath(
            Long currentId,
            List<Long> currentPath,
            List<List<Long>> allPaths,
            DependencyGraph graph,
            Set<Long> criticalTaskIds,
            Map<Long, Integer> earlyStart,
            Map<Long, Integer> earlyFinish,
            Map<String, DependencyType> edgeTypes,
            int projectDuration) {

        currentPath.add(currentId);
        TaskNode node = graph.getNodes().get(currentId);

        List<Long> validCriticalSuccessors = new ArrayList<>();
        if (node != null) {
            int curEs = earlyStart.get(currentId);
            int curEf = earlyFinish.get(currentId);
            for (TaskNode succ : node.getSuccessors()) {
                long succId = succ.getTask().getId();
                if (!criticalTaskIds.contains(succId)) continue;
                DependencyType type = edgeTypes.getOrDefault(currentId + "->" + succId, DependencyType.FINISH_TO_START);
                boolean tightEdge = switch (type) {
                    case FINISH_TO_START -> earlyStart.get(succId) == curEf;
                    case START_TO_START -> earlyStart.get(succId) == curEs;
                    case FINISH_TO_FINISH -> earlyFinish.get(succId) == curEf;
                    case START_TO_FINISH -> earlyFinish.get(succId) == curEs;
                };
                if (tightEdge) {
                    validCriticalSuccessors.add(succId);
                }
            }
        }
        Collections.sort(validCriticalSuccessors);

        if (validCriticalSuccessors.isEmpty()) {
            if (earlyFinish.get(currentId) == projectDuration) {
                allPaths.add(new ArrayList<>(currentPath));
            }
        } else {
            for (Long succId : validCriticalSuccessors) {
                dfsCriticalPath(succId, currentPath, allPaths, graph, criticalTaskIds, earlyStart, earlyFinish, edgeTypes, projectDuration);
            }
        }

        currentPath.remove(currentPath.size() - 1);
    }
}
