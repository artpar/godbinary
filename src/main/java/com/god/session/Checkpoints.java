package com.god.session;

import com.god.llm.message.Message;

import java.util.ArrayList;
import java.util.List;

/**
 * Stateless utility functions for checkpoint operations.
 * Pure functions with no dependencies - fully testable in isolation.
 */
public final class Checkpoints {

    private static final String SUMMARIZATION_PROMPT_PREFIX = """
        Summarize this conversation for a self-modifying Java program called GOD Binary.

        Focus on:
        - Classes compiled and deployed
        - Instances created
        - Key actions taken and their outcomes
        - Current state of the system

        Be concise. This summary will be used as context for future turns.

        Conversation:
        """;

    private Checkpoints() {
        // Utility class - prevent instantiation
    }

    /**
     * Check if a checkpoint is needed based on message count since last checkpoint.
     *
     * @param messagesSinceCheckpoint number of messages since last checkpoint (or session start)
     * @param threshold               threshold to trigger checkpoint
     * @return true if checkpoint should be created
     */
    public static boolean shouldCheckpoint(int messagesSinceCheckpoint, int threshold) {
        return messagesSinceCheckpoint >= threshold;
    }

    /**
     * Build the summarization prompt from a list of messages.
     *
     * @param messages messages to summarize
     * @return prompt string for the summarization LLM call
     */
    public static String buildSummarizationPrompt(List<Message> messages) {
        StringBuilder sb = new StringBuilder(SUMMARIZATION_PROMPT_PREFIX);
        sb.append("\n");

        for (Message msg : messages) {
            sb.append(msg.role().name()).append(": ");
            String text = msg.getText();
            if (text != null && !text.isEmpty()) {
                sb.append(text);
            } else {
                sb.append("[tool interaction]");
            }
            sb.append("\n\n");
        }

        return sb.toString();
    }

    /**
     * Build the context for an LLM call, including checkpoint summary as assistant preamble.
     *
     * @param checkpoint     the latest checkpoint (may be null)
     * @param recentMessages messages since the checkpoint
     * @return list of messages to use as context
     */
    public static List<Message> buildContextWithCheckpoint(
            Checkpoint checkpoint,
            List<Message> recentMessages) {

        List<Message> result = new ArrayList<>();

        if (checkpoint != null && checkpoint.summary() != null && !checkpoint.summary().isEmpty()) {
            result.add(Message.assistant(
                "Here's what we've done so far in this session:\n\n" +
                checkpoint.summary() +
                "\n\nI'm ready to continue from where we left off."
            ));
        }

        result.addAll(recentMessages);
        return result;
    }
}
