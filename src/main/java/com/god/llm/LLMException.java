package com.god.llm;

/**
 * Exception thrown by LLM operations.
 */
public class LLMException extends RuntimeException {

    private final int statusCode;
    private final String errorType;

    public LLMException(String message) {
        super(message);
        this.statusCode = -1;
        this.errorType = null;
    }

    public LLMException(String message, Throwable cause) {
        super(message, cause);
        this.statusCode = -1;
        this.errorType = null;
    }

    public LLMException(int statusCode, String errorType, String message) {
        super(message);
        this.statusCode = statusCode;
        this.errorType = errorType;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getErrorType() {
        return errorType;
    }

    public boolean isRateLimited() {
        return statusCode == 429 || "rate_limit_error".equals(errorType);
    }

    public boolean isOverloaded() {
        return statusCode == 529 || "overloaded_error".equals(errorType);
    }

    public boolean isRetryable() {
        return isRateLimited() || isOverloaded() || statusCode >= 500;
    }
}
