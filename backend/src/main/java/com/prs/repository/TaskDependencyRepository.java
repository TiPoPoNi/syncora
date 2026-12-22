package com.prs.repository;

import com.prs.entity.TaskDependency;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TaskDependencyRepository extends JpaRepository<TaskDependency, Long> {
    List<TaskDependency> findByPredecessorTaskId(Long predecessorTaskId);
    List<TaskDependency> findBySuccessorTaskId(Long successorTaskId);
    List<TaskDependency> findBySuccessorTaskProjectId(Long projectId);
    boolean existsByPredecessorTaskIdAndSuccessorTaskId(Long predecessorTaskId, Long successorTaskId);

    @Query("SELECT d FROM TaskDependency d " +
           "JOIN FETCH d.predecessorTask " +
           "JOIN FETCH d.successorTask s " +
           "WHERE s.project.id = :projectId")
    List<TaskDependency> findByProjectIdWithTasks(@Param("projectId") Long projectId);
}
