package com.flowforge.audit.service;

import com.flowforge.common.event.FlowForgeAuditEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AuditEventListener {

    private final AuditService auditService;

    @EventListener
    public void onAuditEvent(FlowForgeAuditEvent event) {
        auditService.record(event);
    }
}
