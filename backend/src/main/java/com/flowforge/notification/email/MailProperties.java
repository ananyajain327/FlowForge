package com.flowforge.notification.email;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "flowforge.mail")
public class MailProperties {

    private boolean enabled = false;
    private String from = "noreply@flowforge.local";
    private int maxRetries = 3;
    private long retryDelaySeconds = 60;
    private boolean schedulerEnabled = true;
    private long pollIntervalMs = 30000;
    private int claimBatchSize = 25;
    private long processingTimeoutSeconds = 300;
}
