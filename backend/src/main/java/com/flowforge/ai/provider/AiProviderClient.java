package com.flowforge.ai.provider;

public interface AiProviderClient {

    String getProviderName();

    AiCompletionResult generate(AiCompletionRequest request);
}
