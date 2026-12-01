package com.flowforge.ai.provider;

import com.flowforge.ai.config.AiProperties;
import com.flowforge.ai.entity.AiUsageLog;
import com.flowforge.ai.repository.AiUsageLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AiProviderRouter {

    private final AiProperties properties;
    private final List<AiProviderClient> clients;
    private final MockAiProviderClient mockClient;
    private final AiRateLimiter rateLimiter;
    private final AiUsageLogRepository usageLogRepository;

    public AiCompletionResult execute(UUID orgId, UUID userId, AiCompletionRequest request) {
        long startMs = System.currentTimeMillis();
        if (!properties.isEnabled()) {
            recordUsage(orgId, userId, request.featureType(), "disabled", "none",
                null, null, null, 0L, false, false, "AI Copilot is disabled (AI_ENABLED=false)");
            throw new AiProviderException(
                "AI Copilot is currently disabled. Set AI_ENABLED=true to enable it.", false, 503
            );
        }

        rateLimiter.checkAndAcquire(orgId, userId, properties.getRateLimitPerMinute());

        AiProviderClient client = resolveClient();
        int maxAttempts = Math.max(1, 1 + properties.getMaxRetries());
        AiProviderException lastEx = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                AiCompletionResult result = client.generate(request);
                long latency = System.currentTimeMillis() - startMs;
                recordUsage(
                    orgId, userId, request.featureType(),
                    result.provider(), result.model(),
                    result.promptTokens(), result.completionTokens(), result.totalTokens(),
                    latency, true, result.mockMode(), null
                );
                return result;
            } catch (AiProviderException ex) {
                lastEx = ex;
                if (!ex.isRetryable() || attempt == maxAttempts) {
                    break;
                }
                log.warn("Transient AI provider error on attempt {}/{}: {}", attempt, maxAttempts, ex.getMessage());
            }
        }

        long latency = System.currentTimeMillis() - startMs;
        String errMsg = lastEx != null ? lastEx.getMessage() : "Unknown AI provider error";
        recordUsage(
            orgId, userId, request.featureType(),
            client.getProviderName(),
            properties.getModel() != null ? properties.getModel() : "unknown",
            null, null, null,
            latency, false, "mock".equalsIgnoreCase(client.getProviderName()), errMsg
        );
        throw lastEx != null ? lastEx : new AiProviderException("AI provider failed", false, 502);
    }

    public AiProviderClient resolveClient() {
        String configured = properties.getProvider() == null
            ? "mock"
            : properties.getProvider().trim().toLowerCase(Locale.ROOT);
        if ("mock".equals(configured)) {
            return mockClient;
        }
        if (!properties.hasApiKey()) {
            if (properties.isMockEnabled()) {
                return mockClient;
            }
            throw new AiProviderException(
                "AI_API_KEY is not configured for provider '" + configured + "' and mock mode is disabled.",
                false,
                503
            );
        }
        return clients.stream()
            .filter(c -> c.getProviderName().equalsIgnoreCase(configured))
            .findFirst()
            .orElseThrow(() -> new AiProviderException(
                "Unsupported AI provider configured: " + configured, false, 500
            ));
    }

    private void recordUsage(
        UUID orgId,
        UUID userId,
        String featureType,
        String provider,
        String model,
        Integer promptTokens,
        Integer completionTokens,
        Integer totalTokens,
        long latencyMs,
        boolean success,
        boolean mockMode,
        String errorMessage
    ) {
        try {
            AiUsageLog logEntry = new AiUsageLog();
            logEntry.setOrganizationId(orgId);
            logEntry.setUserId(userId);
            logEntry.setFeatureType(featureType != null ? featureType : "CHAT");
            logEntry.setProvider(provider);
            logEntry.setModel(model);
            logEntry.setPromptTokens(promptTokens);
            logEntry.setCompletionTokens(completionTokens);
            logEntry.setTotalTokens(totalTokens);
            logEntry.setEstimatedCostUsd(null); // Never invent cost when provider pricing/billing isn't returned
            logEntry.setLatencyMs(Math.max(0L, latencyMs));
            logEntry.setSuccess(success);
            logEntry.setMockMode(mockMode);
            logEntry.setErrorMessage(errorMessage == null ? null
                : (errorMessage.length() <= 500 ? errorMessage : errorMessage.substring(0, 500)));
            usageLogRepository.save(logEntry);
        } catch (Exception ex) {
            log.warn("Failed to persist AI usage log: {}", ex.getMessage());
        }
    }
}
