package com.flowforge.ai.provider;

import lombok.Getter;

@Getter
public class AiProviderException extends RuntimeException {

    private final boolean retryable;
    private final int statusCode;
    private final long retryAfterSeconds;

    public AiProviderException(String message, boolean retryable, int statusCode) {
        this(message, retryable, statusCode, 0L);
    }

    public AiProviderException(String message, boolean retryable, int statusCode, long retryAfterSeconds) {
        super(message);
        this.retryable = retryable;
        this.statusCode = statusCode;
        this.retryAfterSeconds = Math.max(0L, retryAfterSeconds);
    }

    public AiProviderException(String message, Throwable cause, boolean retryable) {
        super(message, cause);
        this.retryable = retryable;
        this.statusCode = 503;
        this.retryAfterSeconds = 0L;
    }
}
