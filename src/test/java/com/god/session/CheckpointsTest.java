package com.god.session;

import com.god.llm.message.Message;
import com.god.llm.message.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the Checkpoints utility class.
 * Pure function tests - no mocks needed.
 */
@DisplayName("Checkpoints Utility Tests")
class CheckpointsTest {

    @Test
    @DisplayName("shouldCheckpoint returns false when below threshold")
    void shouldCheckpoint_returnsFalse_whenBelowThreshold() {
        assertFalse(Checkpoints.shouldCheckpoint(5, 20));
        assertFalse(Checkpoints.shouldCheckpoint(0, 20));
        assertFalse(Checkpoints.shouldCheckpoint(19, 20));
    }

    @Test
    @DisplayName("shouldCheckpoint returns true when at or above threshold")
    void shouldCheckpoint_returnsTrue_whenAtOrAboveThreshold() {
        assertTrue(Checkpoints.shouldCheckpoint(20, 20));
        assertTrue(Checkpoints.shouldCheckpoint(21, 20));
        assertTrue(Checkpoints.shouldCheckpoint(100, 20));
    }

    @Test
    @DisplayName("shouldCheckpoint handles edge cases")
    void shouldCheckpoint_handlesEdgeCases() {
        assertTrue(Checkpoints.shouldCheckpoint(0, 0));
        assertTrue(Checkpoints.shouldCheckpoint(1, 1));
        assertFalse(Checkpoints.shouldCheckpoint(0, 1));
    }

    @Test
    @DisplayName("buildSummarizationPrompt formats messages correctly")
    void buildSummarizationPrompt_formatsMessages() {
        List<Message> messages = List.of(
            Message.user("Hello, how are you?"),
            Message.assistant("I'm doing well, thank you!")
        );

        String prompt = Checkpoints.buildSummarizationPrompt(messages);

        assertTrue(prompt.contains("USER:"));
        assertTrue(prompt.contains("Hello, how are you?"));
        assertTrue(prompt.contains("ASSISTANT:"));
        assertTrue(prompt.contains("I'm doing well, thank you!"));
        assertTrue(prompt.contains("GOD Binary"));
    }

    @Test
    @DisplayName("buildSummarizationPrompt handles empty messages")
    void buildSummarizationPrompt_handlesEmptyMessages() {
        List<Message> messages = List.of();

        String prompt = Checkpoints.buildSummarizationPrompt(messages);

        assertNotNull(prompt);
        assertTrue(prompt.contains("GOD Binary"));
    }

    @Test
    @DisplayName("buildSummarizationPrompt handles messages with null text")
    void buildSummarizationPrompt_handlesNullText() {
        // Tool use messages may have null text
        Message toolUse = Message.toolUse("id", "compile", java.util.Map.of("code", "test"));

        List<Message> messages = List.of(toolUse);

        String prompt = Checkpoints.buildSummarizationPrompt(messages);

        assertNotNull(prompt);
        assertTrue(prompt.contains("[tool interaction]"));
    }

    @Test
    @DisplayName("buildContextWithCheckpoint adds assistant preamble when checkpoint exists")
    void buildContextWithCheckpoint_addsAssistantPreamble() {
        Checkpoint checkpoint = new Checkpoint(1, 1, 10, "Summary of previous conversation", Instant.now());
        List<Message> recentMessages = List.of(Message.user("New question"));

        List<Message> result = Checkpoints.buildContextWithCheckpoint(checkpoint, recentMessages);

        assertEquals(2, result.size());
        assertEquals(Role.ASSISTANT, result.get(0).role());
        assertTrue(result.get(0).getText().contains("Summary of previous conversation"));
        assertTrue(result.get(0).getText().contains("Here's what we've done"));
        assertEquals(Role.USER, result.get(1).role());
        assertEquals("New question", result.get(1).getText());
    }

    @Test
    @DisplayName("buildContextWithCheckpoint returns only messages when no checkpoint")
    void buildContextWithCheckpoint_noCheckpoint_justMessages() {
        List<Message> recentMessages = List.of(
            Message.user("First question"),
            Message.assistant("First answer")
        );

        List<Message> result = Checkpoints.buildContextWithCheckpoint(null, recentMessages);

        assertEquals(2, result.size());
        assertEquals("First question", result.get(0).getText());
        assertEquals("First answer", result.get(1).getText());
    }

    @Test
    @DisplayName("buildContextWithCheckpoint handles empty recent messages")
    void buildContextWithCheckpoint_handlesEmptyRecentMessages() {
        Checkpoint checkpoint = new Checkpoint(1, 1, 10, "Summary", Instant.now());
        List<Message> recentMessages = List.of();

        List<Message> result = Checkpoints.buildContextWithCheckpoint(checkpoint, recentMessages);

        assertEquals(1, result.size());
        assertEquals(Role.ASSISTANT, result.get(0).role());
    }

    @Test
    @DisplayName("buildContextWithCheckpoint handles checkpoint with empty summary")
    void buildContextWithCheckpoint_handlesEmptySummary() {
        Checkpoint checkpoint = new Checkpoint(1, 1, 10, "", Instant.now());
        List<Message> recentMessages = List.of(Message.user("Question"));

        List<Message> result = Checkpoints.buildContextWithCheckpoint(checkpoint, recentMessages);

        // Should skip preamble for empty summary
        assertEquals(1, result.size());
        assertEquals("Question", result.get(0).getText());
    }

    @Test
    @DisplayName("buildContextWithCheckpoint handles checkpoint with null summary")
    void buildContextWithCheckpoint_handlesNullSummary() {
        Checkpoint checkpoint = new Checkpoint(1, 1, 10, null, Instant.now());
        List<Message> recentMessages = List.of(Message.user("Question"));

        List<Message> result = Checkpoints.buildContextWithCheckpoint(checkpoint, recentMessages);

        // Should skip preamble for null summary
        assertEquals(1, result.size());
        assertEquals("Question", result.get(0).getText());
    }
}
