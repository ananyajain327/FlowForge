package com.flowforge.sla.repository;

import com.flowforge.sla.entity.SlaEscalationRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface SlaEscalationRuleRepository extends JpaRepository<SlaEscalationRule, UUID> {

    @Query("""
        SELECT r FROM SlaEscalationRule r
        LEFT JOIN FETCH r.targetUser
        WHERE r.slaPolicy.id = :policyId
        ORDER BY r.escalationLevel ASC
        """)
    List<SlaEscalationRule> findBySlaPolicyIdOrderByEscalationLevelAsc(@Param("policyId") UUID policyId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM SlaEscalationRule r WHERE r.slaPolicy.id = :policyId")
    void deleteBySlaPolicyId(@Param("policyId") UUID policyId);
}
