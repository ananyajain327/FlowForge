package com.flowforge.workflow;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface WorkflowFormDefinitionRepository extends JpaRepository<WorkflowFormDefinition, UUID> {

    Optional<WorkflowFormDefinition> findByWorkflowVersionId(UUID workflowVersionId);
}
