package com.god.data;

/**
 * LLM's suggestion for what to change.
 */
public record Proposal(
    String targetClass,
    String targetMethod,
    ModificationType type,
    String reasoning,
    String code
) {
    public enum ModificationType {
        REPLACE_METHOD,
        ADD_METHOD,
        ADD_CLASS,
        ADD_FIELD,
        DELETE
    }
}
