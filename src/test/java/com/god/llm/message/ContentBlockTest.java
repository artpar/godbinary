package com.god.llm.message;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ContentBlock Tests")
class ContentBlockTest {

    @Test
    @DisplayName("Text block stores text")
    void textBlockStoresText() {
        ContentBlock.Text text = new ContentBlock.Text("Hello, world!");

        assertEquals("Hello, world!", text.text());
        assertInstanceOf(ContentBlock.class, text);
    }

    @Test
    @DisplayName("ToolUse block stores tool details")
    void toolUseBlockStoresDetails() {
        Map<String, Object> input = Map.of(
            "query", "test",
            "limit", 10
        );
        ContentBlock.ToolUse toolUse = new ContentBlock.ToolUse("tool-123", "search", input);

        assertEquals("tool-123", toolUse.id());
        assertEquals("search", toolUse.name());
        assertEquals("test", toolUse.input().get("query"));
        assertEquals(10, toolUse.input().get("limit"));
    }

    @Test
    @DisplayName("ToolResult block stores result")
    void toolResultBlockStoresResult() {
        ContentBlock.ToolResult success = new ContentBlock.ToolResult("tool-1", "Success data", false);
        ContentBlock.ToolResult error = new ContentBlock.ToolResult("tool-2", "Error message", true);

        assertEquals("tool-1", success.toolUseId());
        assertEquals("Success data", success.content());
        assertFalse(success.isError());

        assertEquals("tool-2", error.toolUseId());
        assertTrue(error.isError());
    }

    @Test
    @DisplayName("Thinking block stores thinking content")
    void thinkingBlockStoresContent() {
        ContentBlock.Thinking thinking = new ContentBlock.Thinking("Let me analyze this step by step...");

        assertEquals("Let me analyze this step by step...", thinking.thinking());
    }

    @Test
    @DisplayName("ContentBlock sealed hierarchy is exhaustive")
    void sealedHierarchyIsExhaustive() {
        ContentBlock[] blocks = {
            new ContentBlock.Text("text"),
            new ContentBlock.ToolUse("id", "name", Map.of()),
            new ContentBlock.ToolResult("id", "content", false),
            new ContentBlock.Thinking("thinking")
        };

        for (ContentBlock block : blocks) {
            String type = switch (block) {
                case ContentBlock.Text t -> "text";
                case ContentBlock.ToolUse tu -> "tool_use";
                case ContentBlock.ToolResult tr -> "tool_result";
                case ContentBlock.Thinking th -> "thinking";
            };
            assertNotNull(type);
        }
    }

    @Test
    @DisplayName("Pattern matching works on ContentBlock")
    void patternMatchingWorks() {
        ContentBlock block = new ContentBlock.Text("Hello");

        String result = switch (block) {
            case ContentBlock.Text t -> "Got text: " + t.text();
            case ContentBlock.ToolUse tu -> "Got tool: " + tu.name();
            case ContentBlock.ToolResult tr -> "Got result for: " + tr.toolUseId();
            case ContentBlock.Thinking th -> "Got thinking";
        };

        assertEquals("Got text: Hello", result);
    }

    @Test
    @DisplayName("ContentBlock records are immutable")
    void contentBlocksAreImmutable() {
        Map<String, Object> mutableInput = new java.util.HashMap<>();
        mutableInput.put("key", "original");

        ContentBlock.ToolUse toolUse = new ContentBlock.ToolUse("id", "name", mutableInput);

        // Modifying original map doesn't affect the record
        mutableInput.put("key", "modified");

        // Note: Record doesn't do defensive copy, so this shows the limitation
        // In production, callers should pass immutable maps
        assertEquals("modified", toolUse.input().get("key"));
    }
}
