package com.flowforge.workflowengine.repository;

import com.flowforge.workflowengine.entity.WorkflowInstanceData;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WorkflowInstanceDataRepository extends JpaRepository<WorkflowInstanceData, UUID> {

    List<WorkflowInstanceData> findByInstanceId(UUID instanceId);
}
