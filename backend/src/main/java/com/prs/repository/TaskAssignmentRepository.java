package com.prs.repository;

import com.prs.entity.TaskAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TaskAssignmentRepository extends JpaRepository<TaskAssignment, Long> {
    List<TaskAssignment> findByTaskId(Long taskId);
    List<TaskAssignment> findByWorkerId(Long workerId);
    List<TaskAssignment> findByVendorId(Long vendorId);
    List<TaskAssignment> findByTaskProjectId(Long projectId);

    @Query("SELECT DISTINCT a FROM TaskAssignment a " +
           "JOIN FETCH a.task t " +
           "JOIN FETCH t.project p " +
           "LEFT JOIN FETCH a.worker " +
           "LEFT JOIN FETCH a.vendor")
    List<TaskAssignment> findAllWithRelations();

    @Query("SELECT DISTINCT a FROM TaskAssignment a " +
           "JOIN FETCH a.task t " +
           "JOIN FETCH t.project p " +
           "LEFT JOIN FETCH a.worker " +
           "LEFT JOIN FETCH a.vendor " +
           "WHERE p.organization.id = :orgId")
    List<TaskAssignment> findByOrganizationIdWithRelations(@Param("orgId") Long orgId);

    @Query("SELECT DISTINCT a FROM TaskAssignment a " +
           "JOIN FETCH a.task t " +
           "JOIN FETCH t.project p " +
           "LEFT JOIN FETCH a.worker " +
           "LEFT JOIN FETCH a.vendor " +
           "WHERE p.id = :projectId")
    List<TaskAssignment> findByTaskProjectIdWithRelations(@Param("projectId") Long projectId);

    @Query("SELECT DISTINCT a FROM TaskAssignment a " +
           "JOIN FETCH a.task t " +
           "LEFT JOIN FETCH a.worker " +
           "LEFT JOIN FETCH a.vendor " +
           "WHERE a.worker.id = :workerId")
    List<TaskAssignment> findByWorkerIdWithRelations(@Param("workerId") Long workerId);
}
