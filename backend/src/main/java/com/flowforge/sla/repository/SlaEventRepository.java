package com.flowforge.sla.repository;

import com.flowforge.sla.entity.SlaEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SlaEventRepository extends JpaRepository<SlaEvent, UUID> {

    List<SlaEvent> findByTaskIdAndOrganizationIdOrderByOccurredAtAsc(UUID taskId, UUID organizationId);
}
