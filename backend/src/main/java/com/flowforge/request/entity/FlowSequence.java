package com.flowforge.request.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "flow_sequences")
public class FlowSequence {

    @EmbeddedId
    private FlowSequenceId id;

    @Column(name = "next_val", nullable = false)
    private long nextVal = 1L;
}
