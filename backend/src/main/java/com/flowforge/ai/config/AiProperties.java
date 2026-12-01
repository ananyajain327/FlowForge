package com.flowforge.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "flowforge.ai")
public class AiProperties {

    private boolean enabled = true;
    private String provider = "gemini";
    private String apiKey = "";
    private String model = "gemini-2.0-flash";
    private String baseUrl = "";
    private int timeoutSeconds = 30;
    private int maxRetries = 2;
    private int rateLimitPerMinute = 20;
    private boolean mockEnabled = true;

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank()
            && !apiKey.startsWith("replace_with") && !apiKey.startsWith("REPLACE_WITH");
    }
}
