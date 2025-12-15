package com.god.llm;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("LLMException Tests")
class LLMExceptionTest {

    @Test
    @DisplayName("Basic exception with message")
    void basicExceptionWithMessage() {
        LLMException ex = new LLMException("Something went wrong");

        assertEquals("Something went wrong", ex.getMessage());
        assertEquals(-1, ex.getStatusCode());
        assertNull(ex.getErrorType());
    }

    @Test
    @DisplayName("Exception with cause")
    void exceptionWithCause() {
        RuntimeException cause = new RuntimeException("Original error");
        LLMException ex = new LLMException("Wrapped", cause);

        assertEquals("Wrapped", ex.getMessage());
        assertEquals(cause, ex.getCause());
    }

    @Test
    @DisplayName("Exception with status code and type")
    void exceptionWithStatusCodeAndType() {
        LLMException ex = new LLMException(400, "invalid_request_error", "Bad request");

        assertEquals(400, ex.getStatusCode());
        assertEquals("invalid_request_error", ex.getErrorType());
        assertEquals("Bad request", ex.getMessage());
    }

    @Test
    @DisplayName("Rate limit detection by status code")
    void rateLimitDetectionByStatusCode() {
        LLMException ex = new LLMException(429, "other_type", "Rate limited");

        assertTrue(ex.isRateLimited());
        assertTrue(ex.isRetryable());
    }

    @Test
    @DisplayName("Rate limit detection by error type")
    void rateLimitDetectionByErrorType() {
        LLMException ex = new LLMException(400, "rate_limit_error", "Rate limited");

        assertTrue(ex.isRateLimited());
        assertTrue(ex.isRetryable());
    }

    @Test
    @DisplayName("Overloaded detection by status code")
    void overloadedDetectionByStatusCode() {
        LLMException ex = new LLMException(529, "other", "Overloaded");

        assertTrue(ex.isOverloaded());
        assertTrue(ex.isRetryable());
    }

    @Test
    @DisplayName("Overloaded detection by error type")
    void overloadedDetectionByErrorType() {
        LLMException ex = new LLMException(400, "overloaded_error", "Overloaded");

        assertTrue(ex.isOverloaded());
        assertTrue(ex.isRetryable());
    }

    @Test
    @DisplayName("Server errors are retryable")
    void serverErrorsAreRetryable() {
        LLMException ex500 = new LLMException(500, "server_error", "Internal error");
        LLMException ex502 = new LLMException(502, "bad_gateway", "Bad gateway");
        LLMException ex503 = new LLMException(503, "unavailable", "Unavailable");

        assertTrue(ex500.isRetryable());
        assertTrue(ex502.isRetryable());
        assertTrue(ex503.isRetryable());
    }

    @Test
    @DisplayName("Client errors are not retryable")
    void clientErrorsAreNotRetryable() {
        LLMException ex400 = new LLMException(400, "invalid_request", "Bad request");
        LLMException ex401 = new LLMException(401, "unauthorized", "Unauthorized");
        LLMException ex403 = new LLMException(403, "forbidden", "Forbidden");

        assertFalse(ex400.isRetryable());
        assertFalse(ex401.isRetryable());
        assertFalse(ex403.isRetryable());
    }

    @Test
    @DisplayName("Basic exception is not retryable")
    void basicExceptionIsNotRetryable() {
        LLMException ex = new LLMException("Generic error");

        assertFalse(ex.isRateLimited());
        assertFalse(ex.isOverloaded());
        assertFalse(ex.isRetryable());
    }
}
