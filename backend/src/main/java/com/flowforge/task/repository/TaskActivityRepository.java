package com.flowforge.task.repository;

import com.flowforge.task.entity.TaskActivity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface TaskActivityRepository extends JpaRepository<TaskActivity, UUID> {

    @Query("""
        SELECT a FROM TaskActivity a
        LEFT JOIN FETCH a.actor
        WHERE a.task.id = :taskId AND a.organizationId = :orgId
        ORDER BY a.occurredAt ASC
        """)
    List<TaskActivity> findByTaskIdAndOrgOrderByOccurredAtAsc(
        @Param("taskId") UUID taskId,
        @Param("orgId") UUID orgId
    );
}
