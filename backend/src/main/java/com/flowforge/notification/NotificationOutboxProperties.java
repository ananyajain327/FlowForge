package com.flowforge.notification;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "flowforge.notification-outbox")
public class NotificationOutboxProperties {

    private boolean schedulerEnabled = true;
    private long pollIntervalMs = 30000;
    private int claimBatchSize = 25;
    private int maxRetries = 3;
    private long retryDelaySeconds = 60;
    private long retryMaxDelaySeconds = 3600;
    private long processingTimeoutSeconds = 300;
}
