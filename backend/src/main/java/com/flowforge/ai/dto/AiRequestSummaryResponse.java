package com.flowforge.ai.dto;

import java.util.List;
import java.util.UUID;

public record AiRequestSummaryResponse(
    boolean aiGenerated,
    boolean mockMode,
    String provider,
    String model,
    UUID requestId,
    String requestNumber,
    String summary,
    String purpose,
    List<String> facts,
    List<String> missingInformation,
    List<String> potentialConcerns,
    List<String> suggestedQuestions,
    String requiredAction,
    String decisionSupportSuggestion,
    String notice
) {
}
