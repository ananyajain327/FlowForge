package com.flowforge.task.repository;

import com.flowforge.task.entity.TaskAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface TaskAssignmentRepository extends JpaRepository<TaskAssignment, UUID> {

    @Query("""
        SELECT a FROM TaskAssignment a
        LEFT JOIN FETCH a.assigneeUser
        LEFT JOIN FETCH a.assigneeRole
        LEFT JOIN FETCH a.assignedBy
        WHERE a.task.id = :taskId AND a.organizationId = :orgId
        ORDER BY a.assignedAt ASC
        """)
    List<TaskAssignment> findByTaskIdAndOrgOrderByAssignedAtAsc(
        @Param("taskId") UUID taskId,
        @Param("orgId") UUID orgId
    );
}
