package com.god.llm.message;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ChatResponse Tests")
class ChatResponseTest {

    @Test
    @DisplayName("Builder creates response")
    void builderCreatesResponse() {
        ChatResponse response = ChatResponse.builder()
            .id("msg-123")
            .model("claude-haiku-4-5")
            .addText("Hello!")
            .stopReason(StopReason.END_TURN)
            .usage(new Usage(100, 50, 0))
            .build();

        assertEquals("msg-123", response.id());
        assertEquals("claude-haiku-4-5", response.model());
        assertEquals("Hello!", response.getText());
        assertEquals(StopReason.END_TURN, response.stopReason());
        assertEquals(100, response.usage().inputTokens());
        assertEquals(50, response.usage().outputTokens());
    }

    @Test
    @DisplayName("getText combines multiple text blocks")
    void getTextCombinesBlocks() {
        ChatResponse response = ChatResponse.builder()
            .id("msg-1")
            .addText("Part 1")
            .addText("Part 2")
            .build();

        assertEquals("Part 1\nPart 2", response.getText());
    }

    @Test
    @DisplayName("getThinking returns thinking content")
    void getThinkingReturnsContent() {
        ChatResponse response = ChatResponse.builder()
            .id("msg-1")
            .addThinking("Analyzing the problem...")
            .addText("Here's my answer")
            .build();

        assertEquals("Analyzing the problem...", response.getThinking());
        assertEquals("Here's my answer", response.getText());
    }

    @Test
    @DisplayName("getToolUses returns tool use blocks")
    void getToolUsesReturnsBlocks() {
        ChatResponse response = ChatResponse.builder()
            .id("msg-1")
            .addToolUse("tool-1", "search", Map.of("query", "test"))
            .addToolUse("tool-2", "calculate", Map.of("x", 5))
            .addText("Some text")
            .stopReason(StopReason.TOOL_USE)
            .build();

        var toolUses = response.getToolUses();
        assertEquals(2, toolUses.size());
        assertEquals("search", toolUses.get(0).name());
        assertEquals("calculate", toolUses.get(1).name());
    }

    @Test
    @DisplayName("hasToolCalls detects tool use")
    void hasToolCallsDetectsToolUse() {
        ChatResponse withTools = ChatResponse.builder()
            .id("msg-1")
            .addToolUse("tool-1", "search", Map.of())
            .stopReason(StopReason.TOOL_USE)
            .build();

        ChatResponse withoutTools = ChatResponse.builder()
            .id("msg-2")
            .addText("Just text")
            .stopReason(StopReason.END_TURN)
            .build();

        assertTrue(withTools.hasToolCalls());
        assertFalse(withoutTools.hasToolCalls());
    }

    @Test
    @DisplayName("hasToolCalls also checks stop reason")
    void hasToolCallsChecksStopReason() {
        ChatResponse response = ChatResponse.builder()
            .id("msg-1")
            .stopReason(StopReason.TOOL_USE)
            .build();

        assertTrue(response.hasToolCalls());
    }

    @Test
    @DisplayName("Usage calculates total tokens")
    void usageCalculatesTotalTokens() {
        Usage usage = new Usage(100, 50, 25);

        assertEquals(100, usage.inputTokens());
        assertEquals(50, usage.outputTokens());
        assertEquals(25, usage.thinkingTokens());
        assertEquals(175, usage.totalTokens());
    }

    @Test
    @DisplayName("Empty response returns empty strings")
    void emptyResponseReturnsEmptyStrings() {
        ChatResponse response = ChatResponse.builder()
            .id("msg-empty")
            .build();

        assertEquals("", response.getText());
        assertEquals("", response.getThinking());
        assertTrue(response.getToolUses().isEmpty());
    }
}
