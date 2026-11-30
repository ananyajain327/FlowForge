package com.flowforge.request.service;

import com.flowforge.request.entity.FlowSequence;
import com.flowforge.request.entity.FlowSequenceId;
import com.flowforge.request.repository.FlowSequenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Year;
import java.util.UUID;

/**
 * Concurrency-safe generator for human-readable request (FF-YYYY-NNNNN)
 * and task (TSK-YYYY-NNNNN) numbers using pessimistic row-level locking.
 */
@Service
@RequiredArgsConstructor
public class SequenceGeneratorService {

    private static final String TYPE_REQUEST = "REQUEST";
    private static final String TYPE_TASK = "TASK";

    private final FlowSequenceRepository sequenceRepository;

    @Transactional
    public String nextRequestNumber(UUID organizationId) {
        int year = Year.now().getValue();
        long seq = nextSequenceValue(organizationId, TYPE_REQUEST, year);
        return String.format("FF-%d-%05d", year, seq);
    }

    @Transactional
    public String nextTaskNumber(UUID organizationId) {
        int year = Year.now().getValue();
        long seq = nextSequenceValue(organizationId, TYPE_TASK, year);
        return String.format("TSK-%d-%05d", year, seq);
    }

    private long nextSequenceValue(UUID organizationId, String type, int year) {
        FlowSequenceId id = new FlowSequenceId(organizationId, type, year);
        FlowSequence sequence = sequenceRepository.findByIdForUpdate(id).orElse(null);

        if (sequence == null) {
            try {
                FlowSequence created = new FlowSequence();
                created.setId(id);
                created.setNextVal(2L);
                sequenceRepository.saveAndFlush(created);
                return 1L;
            } catch (DataIntegrityViolationException ex) {
                // Concurrent insert won the race — lock and increment existing row
                sequence = sequenceRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> ex);
            }
        }

        long current = sequence.getNextVal();
        sequence.setNextVal(current + 1L);
        sequenceRepository.save(sequence);
        return current;
    }
}
