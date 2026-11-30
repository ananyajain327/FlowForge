package com.flowforge.workflow;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowTemplateRepository extends JpaRepository<WorkflowTemplate, UUID> {

    List<WorkflowTemplate> findByActiveTrueOrderByCategoryAscNameAsc();

    Optional<WorkflowTemplate> findByIdAndActiveTrue(UUID id);

    Optional<WorkflowTemplate> findByCodeIgnoreCase(String code);
}
