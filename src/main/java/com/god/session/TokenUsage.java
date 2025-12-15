package com.god.session;

/**
 * Aggregated token usage for a session.
 */
public record TokenUsage(
    long totalInputTokens,
    long totalOutputTokens
) {
    public static final TokenUsage ZERO = new TokenUsage(0, 0);

    /**
     * Total tokens used.
     */
    public long totalTokens() {
        return totalInputTokens + totalOutputTokens;
    }

    /**
     * Add usage from a single request.
     */
    public TokenUsage add(int inputTokens, int outputTokens) {
        return new TokenUsage(
            totalInputTokens + inputTokens,
            totalOutputTokens + outputTokens
        );
    }
}
