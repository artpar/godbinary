package com.god.llm.message;

/**
 * Token usage statistics from the API.
 */
public record Usage(
    int inputTokens,
    int outputTokens,
    int thinkingTokens
) {
    public int totalTokens() {
        return inputTokens + outputTokens + thinkingTokens;
    }
}
