package com.flowforge.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "bootstrap_guard")
public class BootstrapGuard {

    @Id
    @Column(name = "id", nullable = false)
    private Short id;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    protected BootstrapGuard() {
    }

    public Short getId() {
        return id;
    }
}