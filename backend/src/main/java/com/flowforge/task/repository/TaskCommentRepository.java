package com.flowforge.task.repository;

import com.flowforge.task.entity.TaskComment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaskCommentRepository extends JpaRepository<TaskComment, UUID> {

    @Query("""
        SELECT c FROM TaskComment c
        JOIN FETCH c.author
        WHERE c.task.id = :taskId AND c.organizationId = :orgId
        ORDER BY c.createdAt ASC
        """)
    List<TaskComment> findByTaskIdAndOrgOrderByCreatedAtAsc(
        @Param("taskId") UUID taskId,
        @Param("orgId") UUID orgId
    );

    Optional<TaskComment> findByIdAndTaskIdAndOrganizationId(UUID id, UUID taskId, UUID organizationId);
}
