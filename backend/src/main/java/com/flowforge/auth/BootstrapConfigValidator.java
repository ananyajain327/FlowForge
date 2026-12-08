package com.flowforge.auth;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class BootstrapConfigValidator {

    private final boolean bootstrapEnabled;
    private final String bootstrapSecret;

    public BootstrapConfigValidator(
        @Value("${flowforge.bootstrap.enabled:false}") boolean bootstrapEnabled,
        @Value("${flowforge.bootstrap.secret:}") String bootstrapSecret
    ) {
        this.bootstrapEnabled = bootstrapEnabled;
        this.bootstrapSecret = bootstrapSecret;
    }

    @PostConstruct
    void validate() {
        if (bootstrapEnabled && (bootstrapSecret == null || bootstrapSecret.isBlank())) {
            throw new IllegalStateException(
                "flowforge.bootstrap.enabled=true requires a non-blank flowforge.bootstrap.secret"
            );
        }
        if (bootstrapEnabled) {
            log.warn("Controlled bootstrap endpoint is ENABLED. This must only be used for explicitly controlled single-tenant deployments.");
        }
    }
}
