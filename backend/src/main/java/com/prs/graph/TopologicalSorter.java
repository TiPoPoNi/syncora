package com.prs.graph;

import com.prs.entity.Priority;
import com.prs.entity.Task;

import java.time.LocalDate;
import java.util.*;

/**
 * Performs Kahn's topological sort using priority- and deadline-aware tie-breaking
 * while preserving strict dependency ordering across the Directed Acyclic Graph.
 */
public class TopologicalSorter {

    public List<TaskNode> sort(DependencyGraph graph) {
        Map<Long, TaskNode> nodes = graph.getNodes();
        Map<Long, Integer> inDegree = new HashMap<>();

        for (Long id : nodes.keySet()) {
            inDegree.put(id, nodes.get(id).getPredecessors().size());
        }

        PriorityQueue<TaskNode> queue = new PriorityQueue<>(taskNodeComparator());
        for (Map.Entry<Long, Integer> entry : inDegree.entrySet()) {
            if (entry.getValue() == 0) {
                queue.add(nodes.get(entry.getKey()));
            }
        }

        List<TaskNode> sorted = new ArrayList<>();
        while (!queue.isEmpty()) {
            TaskNode current = queue.poll();
            sorted.add(current);

            for (TaskNode successor : current.getSuccessors()) {
                Long succId = successor.getTask().getId();
                int updatedInDegree = inDegree.get(succId) - 1;
                inDegree.put(succId, updatedInDegree);
                if (updatedInDegree == 0) {
                    queue.add(successor);
                }
            }
        }

        if (sorted.size() != nodes.size()) {
            throw new IllegalStateException("Cannot topologically sort tasks: dependency graph contains a cycle.");
        }

        return sorted;
    }

    private Comparator<TaskNode> taskNodeComparator() {
        return Comparator
                .comparingInt((TaskNode n) -> priorityRank(n.getTask()))
                .thenComparing(n -> n.getTask().getDeadline(), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(n -> n.getTask().getId(), Comparator.nullsLast(Comparator.naturalOrder()));
    }

    private int priorityRank(Task task) {
        if (task == null || task.getPriority() == null) {
            return 3;
        }
        return switch (task.getPriority()) {
            case CRITICAL -> 0;
            case HIGH -> 1;
            case MEDIUM -> 2;
            case LOW -> 3;
        };
    }
}
