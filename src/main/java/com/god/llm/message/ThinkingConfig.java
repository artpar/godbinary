package com.god.llm.message;

/**
 * Configuration for extended thinking (Claude's reasoning).
 */
public record ThinkingConfig(
    boolean enabled,
    int budgetTokens
) {
    public static ThinkingConfig disabled() {
        return new ThinkingConfig(false, 0);
    }

    public static ThinkingConfig enabled(int budgetTokens) {
        return new ThinkingConfig(true, budgetTokens);
    }
}
