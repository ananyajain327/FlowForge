package com.flowforge.notification.email;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "flowforge.mail.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class EmailDeliveryScheduler {

    private final EmailDeliveryService emailDeliveryService;

    @Scheduled(fixedDelayString = "${flowforge.mail.poll-interval-ms:30000}")
    public void pollEmailQueue() {
        try {
            int processed = emailDeliveryService.processPendingJobs();
            if (processed > 0) {
                log.info("Processed {} queued email delivery jobs.", processed);
            }
        } catch (Exception ex) {
            log.error("Email queue scheduler encountered an error: {}", ex.getMessage());
        }
    }
}
