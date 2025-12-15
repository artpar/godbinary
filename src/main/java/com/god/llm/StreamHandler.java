package com.god.llm;

import com.god.llm.message.ChatResponse;

import java.util.Map;

/**
 * Handler for streaming events from the LLM.
 */
public interface StreamHandler {
    /**
     * Called when the stream starts.
     */
    default void onStart(String messageId) {}

    /**
     * Called for each text delta.
     */
    default void onTextDelta(String text) {}

    /**
     * Called for each thinking delta (extended thinking).
     */
    default void onThinkingDelta(String thinking) {}

    /**
     * Called when a tool use block starts.
     */
    default void onToolUseStart(String toolId, String toolName) {}

    /**
     * Called for each tool input JSON delta.
     */
    default void onToolInputDelta(String toolId, String jsonDelta) {}

    /**
     * Called when a tool use block ends.
     */
    default void onToolUseEnd(String toolId, String toolName, Map<String, Object> input) {}

    /**
     * Called when the stream completes successfully.
     */
    default void onComplete(ChatResponse response) {}

    /**
     * Called when an error occurs.
     */
    default void onError(Exception error) {}

    /**
     * A no-op handler that does nothing.
     */
    StreamHandler NOOP = new StreamHandler() {};

    /**
     * A handler that prints text deltas to stdout.
     */
    static StreamHandler printingHandler() {
        return new StreamHandler() {
            @Override
            public void onTextDelta(String text) {
                System.out.print(text);
            }

            @Override
            public void onComplete(ChatResponse response) {
                System.out.println();
            }
        };
    }
}
