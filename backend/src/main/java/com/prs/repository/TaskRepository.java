package com.prs.repository;

import com.prs.entity.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TaskRepository extends JpaRepository<Task, Long> {
    long countByProjectId(Long projectId);
    List<Task> findByProjectId(Long projectId);

    @Query("SELECT t FROM Task t JOIN FETCH t.project p LEFT JOIN FETCH p.organization")
    List<Task> findAllWithProject();

    @Query("SELECT t FROM Task t JOIN FETCH t.project p JOIN FETCH p.organization o WHERE o.id = :orgId")
    List<Task> findByOrganizationIdWithProject(@Param("orgId") Long orgId);
}
