package com.flowforge.request.repository;

import com.flowforge.request.entity.FlowSequence;
import com.flowforge.request.entity.FlowSequenceId;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface FlowSequenceRepository extends JpaRepository<FlowSequence, FlowSequenceId> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM FlowSequence s WHERE s.id = :id")
    Optional<FlowSequence> findByIdForUpdate(@Param("id") FlowSequenceId id);
}
