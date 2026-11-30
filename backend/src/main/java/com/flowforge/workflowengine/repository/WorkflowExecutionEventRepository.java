package com.flowforge.workflowengine.repository;

import com.flowforge.workflowengine.entity.WorkflowExecutionEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface WorkflowExecutionEventRepository extends JpaRepository<WorkflowExecutionEvent, UUID> {

    @Query("""
        SELECT e FROM WorkflowExecutionEvent e
        LEFT JOIN FETCH e.step
        LEFT JOIN FETCH e.actor
        WHERE e.instance.id = :instanceId
        ORDER BY e.occurredAt ASC
        """)
    List<WorkflowExecutionEvent> findByInstanceIdOrderByOccurredAtAsc(@Param("instanceId") UUID instanceId);
}
