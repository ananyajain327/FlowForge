package com.flowforge.sla.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodic Spring Scheduler that triggers database-backed SLA monitoring and escalations.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "flowforge.sla.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class SlaMonitoringScheduler {

    private final SlaMonitoringService monitoringService;

    @Scheduled(fixedDelayString = "${flowforge.sla.monitor-interval-ms:60000}")
    public void pollSlaDeadlines() {
        int processed = monitoringService.runMonitoringCycle();
        if (processed > 0) {
            log.info("SLA monitoring cycle processed {} record(s)", processed);
        }
    }
}
