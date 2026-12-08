package com.flowforge.auth;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface BootstrapGuardRepository extends JpaRepository<BootstrapGuard, Short> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM BootstrapGuard b WHERE b.id = 1")
    Optional<BootstrapGuard> findSingletonForUpdate();
}
