package com.flowforge.audit.service;

import com.flowforge.common.event.FlowForgeAuditEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AuditEventListener {

    private final AuditService auditService;

    @EventListener
    public void onAuditEvent(FlowForgeAuditEvent event) {
        try {
            auditService.record(event);
        } catch (Exception ex) {
            log.error("Failed to record audit event action={} entityType={}: {}",
                event != null ? event.getAction() : null,
                event != null ? event.getEntityType() : null,
                ex.getMessage());
        }
    }
}
