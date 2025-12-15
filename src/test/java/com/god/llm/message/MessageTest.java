package com.god.llm.message;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Message Tests")
class MessageTest {

    @Test
    @DisplayName("Create user text message")
    void createUserMessage() {
        Message msg = Message.user("Hello, world!");

        assertEquals(Role.USER, msg.role());
        assertEquals(1, msg.content().size());
        assertInstanceOf(ContentBlock.Text.class, msg.content().get(0));
        assertEquals("Hello, world!", msg.getText());
    }

    @Test
    @DisplayName("Create assistant text message")
    void createAssistantMessage() {
        Message msg = Message.assistant("I can help with that.");

        assertEquals(Role.ASSISTANT, msg.role());
        assertEquals("I can help with that.", msg.getText());
    }

    @Test
    @DisplayName("Create tool result message")
    void createToolResultMessage() {
        Message msg = Message.toolResult("tool-123", "Result data");

        assertEquals(Role.USER, msg.role());
        assertEquals(1, msg.content().size());

        ContentBlock.ToolResult result = (ContentBlock.ToolResult) msg.content().get(0);
        assertEquals("tool-123", result.toolUseId());
        assertEquals("Result data", result.content());
        assertFalse(result.isError());
    }

    @Test
    @DisplayName("Create tool error message")
    void createToolErrorMessage() {
        Message msg = Message.toolError("tool-456", "Something went wrong");

        ContentBlock.ToolResult result = (ContentBlock.ToolResult) msg.content().get(0);
        assertEquals("tool-456", result.toolUseId());
        assertTrue(result.isError());
    }

    @Test
    @DisplayName("Create tool use message")
    void createToolUseMessage() {
        Map<String, Object> input = Map.of("key", "value");
        Message msg = Message.toolUse("tool-789", "my_tool", input);

        assertEquals(Role.ASSISTANT, msg.role());
        ContentBlock.ToolUse toolUse = (ContentBlock.ToolUse) msg.content().get(0);
        assertEquals("tool-789", toolUse.id());
        assertEquals("my_tool", toolUse.name());
        assertEquals("value", toolUse.input().get("key"));
    }

    @Test
    @DisplayName("Multiple content blocks combine text")
    void multipleTextBlocksCombine() {
        Message msg = new Message(Role.ASSISTANT, List.of(
            new ContentBlock.Text("First part."),
            new ContentBlock.Text("Second part.")
        ));

        assertEquals("First part.\nSecond part.", msg.getText());
    }

    @Test
    @DisplayName("getText ignores non-text blocks")
    void getTextIgnoresNonTextBlocks() {
        Message msg = new Message(Role.ASSISTANT, List.of(
            new ContentBlock.Text("Text content"),
            new ContentBlock.ToolUse("id", "name", Map.of()),
            new ContentBlock.Thinking("thinking...")
        ));

        assertEquals("Text content", msg.getText());
    }
}
