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
public class GeminiAiProviderClient implements AiProviderClient {

    private static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta";

    private final AiProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public String getProviderName() {
        return "gemini";
    }

    @Override
    public AiCompletionResult generate(AiCompletionRequest request) {
        if (!properties.hasApiKey()) {
            throw new AiProviderException("AI_API_KEY is not configured for Gemini provider", false, 503);
        }

        String baseUrl = (properties.getBaseUrl() != null && !properties.getBaseUrl().isBlank())
            ? properties.getBaseUrl().trim()
            : DEFAULT_BASE_URL;
        String model = (properties.getModel() != null && !properties.getModel().isBlank())
            ? properties.getModel().trim()
            : "gemini-2.0-flash";
        String endpoint = baseUrl + "/models/" + model + ":generateContent";

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("temperature", request.temperature());
        if (request.expectJson()) {
            generationConfig.put("responseMimeType", "application/json");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("system_instruction", Map.of(
            "parts", List.of(Map.of("text", request.systemInstruction()))
        ));
        payload.put("contents", List.of(Map.of(
            "role", "user",
            "parts", List.of(Map.of("text", request.userPrompt()))
        )));
        payload.put("generationConfig", generationConfig);

        int timeoutSec = Math.max(5, properties.getTimeoutSeconds());
        try {
            HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(timeoutSec))
                .build();
            String jsonBody = objectMapper.writeValueAsString(payload);
            HttpRequest httpReq = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(timeoutSec))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", properties.getApiKey())
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();

            HttpResponse<String> response = client.send(httpReq, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 429 || status >= 500) {
                throw new AiProviderException("Gemini provider transient error (HTTP " + status + ")", true, status);
            }
            if (status < 200 || status >= 300) {
                throw new AiProviderException("Gemini provider rejected request (HTTP " + status + ")", false, status);
            }

            JsonNode root = objectMapper.readTree(response.body());
            String text = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText(null);
            if (text == null || text.isBlank()) {
                throw new AiProviderException("Gemini returned an empty response", false, 502);
            }

            JsonNode usage = root.path("usageMetadata");
            Integer promptTokens = usage.has("promptTokenCount") ? usage.get("promptTokenCount").asInt() : null;
            Integer completionTokens = usage.has("candidatesTokenCount") ? usage.get("candidatesTokenCount").asInt() : null;
            Integer totalTokens = usage.has("totalTokenCount") ? usage.get("totalTokenCount").asInt() : null;

            return new AiCompletionResult(text, "gemini", model, promptTokens, completionTokens, totalTokens, false);
        } catch (AiProviderException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new AiProviderException("Gemini network or timeout error: " + ex.getMessage(), ex, true);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AiProviderException("Gemini request interrupted", ex, true);
        } catch (Exception ex) {
            throw new AiProviderException("Failed to parse Gemini response: " + ex.getMessage(), ex, false);
        }
    }
}
