package com.flowforge.workflow;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowVersionRepository extends JpaRepository<WorkflowVersion, UUID> {

    @Query("""
        SELECT v FROM WorkflowVersion v
        JOIN FETCH v.createdBy
        LEFT JOIN FETCH v.publishedBy
        WHERE v.workflow.id = :workflowId
        ORDER BY v.versionNumber DESC
        """)
    List<WorkflowVersion> findByWorkflowIdOrderByVersionNumberDesc(@Param("workflowId") UUID workflowId);

    @Query("""
        SELECT v FROM WorkflowVersion v
        JOIN FETCH v.createdBy
        LEFT JOIN FETCH v.publishedBy
        WHERE v.workflow.id = :workflowId AND v.versionNumber = :versionNumber
        """)
    Optional<WorkflowVersion> findByWorkflowIdAndVersionNumber(
        @Param("workflowId") UUID workflowId,
        @Param("versionNumber") int versionNumber
    );

    Optional<WorkflowVersion> findTopByWorkflowIdOrderByVersionNumberDesc(UUID workflowId);

    List<WorkflowVersion> findByWorkflowIdAndStatus(UUID workflowId, WorkflowVersionStatus status);
}
