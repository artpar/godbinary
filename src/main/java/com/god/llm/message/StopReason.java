package com.god.llm.message;

/**
 * Reason why the model stopped generating.
 */
public enum StopReason {
    END_TURN,      // Model completed normally
    TOOL_USE,      // Model wants to call a tool
    MAX_TOKENS,    // Hit token limit
    STOP_SEQUENCE  // Hit a stop sequence
}
