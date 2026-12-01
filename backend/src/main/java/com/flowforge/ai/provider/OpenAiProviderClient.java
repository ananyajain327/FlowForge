package com.flowforge.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.ai.config.AiProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class OpenAiProviderClient implements AiProviderClient {

    private static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";

    private final AiProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public String getProviderName() {
        return "openai";
    }

    @Override
    public AiCompletionResult generate(AiCompletionRequest request) {
        if (!properties.hasApiKey()) {
            throw new AiProviderException("AI_API_KEY is not configured for OpenAI provider", false, 503);
        }

        String baseUrl = (properties.getBaseUrl() != null && !properties.getBaseUrl().isBlank())
            ? properties.getBaseUrl().trim()
            : DEFAULT_BASE_URL;
        String model = (properties.getModel() != null && !properties.getModel().isBlank())
            ? properties.getModel().trim()
            : "gpt-4o-mini";

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("temperature", request.temperature());
        payload.put("messages", List.of(
            Map.of("role", "system", "content", request.systemInstruction()),
            Map.of("role", "user", "content", request.userPrompt())
        ));
        if (request.expectJson()) {
            payload.put("response_format", Map.of("type", "json_object"));
        }

        int timeoutSec = Math.max(5, properties.getTimeoutSeconds());
        try {
            HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(timeoutSec))
                .build();
            String jsonBody = objectMapper.writeValueAsString(payload);
            HttpRequest httpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/chat/completions"))
                .timeout(Duration.ofSeconds(timeoutSec))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + properties.getApiKey())
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();

            HttpResponse<String> response = client.send(httpReq, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 429 || status >= 500) {
                throw new AiProviderException("OpenAI provider transient error (HTTP " + status + ")", true, status);
            }
            if (status < 200 || status >= 300) {
                throw new AiProviderException("OpenAI provider rejected request (HTTP " + status + ")", false, status);
            }

            JsonNode root = objectMapper.readTree(response.body());
            String text = root.path("choices").path(0).path("message").path("content").asText(null);
            if (text == null || text.isBlank()) {
                throw new AiProviderException("OpenAI returned an empty response", false, 502);
            }

            JsonNode usage = root.path("usage");
            Integer promptTokens = usage.has("prompt_tokens") ? usage.get("prompt_tokens").asInt() : null;
            Integer completionTokens = usage.has("completion_tokens") ? usage.get("completion_tokens").asInt() : null;
            Integer totalTokens = usage.has("total_tokens") ? usage.get("total_tokens").asInt() : null;

            return new AiCompletionResult(text, "openai", model, promptTokens, completionTokens, totalTokens, false);
        } catch (AiProviderException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new AiProviderException("OpenAI network or timeout error: " + ex.getMessage(), ex, true);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AiProviderException("OpenAI request interrupted", ex, true);
        } catch (Exception ex) {
            throw new AiProviderException("Failed to parse OpenAI response: " + ex.getMessage(), ex, false);
        }
    }
}
