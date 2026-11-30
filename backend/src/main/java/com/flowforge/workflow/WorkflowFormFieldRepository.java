package com.flowforge.workflow;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface WorkflowFormFieldRepository extends JpaRepository<WorkflowFormField, UUID> {

    List<WorkflowFormField> findByFormDefinitionIdOrderByDisplayOrderAsc(UUID formDefinitionId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM WorkflowFormField f WHERE f.formDefinition.id = :formDefinitionId")
    void deleteByFormDefinitionId(@Param("formDefinitionId") UUID formDefinitionId);
}
