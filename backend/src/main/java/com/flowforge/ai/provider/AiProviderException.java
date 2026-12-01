package com.flowforge.ai.provider;

import lombok.Getter;

@Getter
public class AiProviderException extends RuntimeException {

    private final boolean retryable;
    private final int statusCode;

    public AiProviderException(String message, boolean retryable, int statusCode) {
        super(message);
        this.retryable = retryable;
        this.statusCode = statusCode;
    }

    public AiProviderException(String message, Throwable cause, boolean retryable) {
        super(message, cause);
        this.retryable = retryable;
        this.statusCode = 503;
    }
}
