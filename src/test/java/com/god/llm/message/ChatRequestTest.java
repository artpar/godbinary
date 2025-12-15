package com.god.llm.message;

import com.god.llm.tool.ToolDefinition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ChatRequest Tests")
class ChatRequestTest {

    @Test
    @DisplayName("Builder creates request with defaults")
    void builderDefaults() {
        ChatRequest request = ChatRequest.builder()
            .userMessage("Hello")
            .build();

        assertEquals("claude-haiku-4-5-20241022", request.model());
        assertEquals(4096, request.maxTokens());
        assertEquals(1, request.messages().size());
        assertFalse(request.stream());
        assertFalse(request.thinking().enabled());
        assertTrue(request.tools().isEmpty());
    }

    @Test
    @DisplayName("Builder sets all properties")
    void builderSetsAllProperties() {
        ToolDefinition tool = ToolDefinition.builder("test_tool")
            .description("A test tool")
            .property("input", "string", "Input value")
            .build();

        ChatRequest request = ChatRequest.builder()
            .model("claude-opus-4")
            .maxTokens(8192)
            .systemPrompt("You are a helpful assistant.")
            .temperature(0.7)
            .userMessage("Hello")
            .assistantMessage("Hi there!")
            .addTool(tool)
            .enableThinking(4000)
            .stream(true)
            .build();

        assertEquals("claude-opus-4", request.model());
        assertEquals(8192, request.maxTokens());
        assertEquals("You are a helpful assistant.", request.systemPrompt());
        assertEquals(0.7, request.temperature());
        assertEquals(2, request.messages().size());
        assertEquals(1, request.tools().size());
        assertTrue(request.thinking().enabled());
        assertEquals(4000, request.thinking().budgetTokens());
        assertTrue(request.stream());
    }

    @Test
    @DisplayName("Builder chains messages correctly")
    void builderChainsMessages() {
        ChatRequest request = ChatRequest.builder()
            .userMessage("First")
            .assistantMessage("Response")
            .userMessage("Second")
            .build();

        List<Message> messages = request.messages();
        assertEquals(3, messages.size());
        assertEquals(Role.USER, messages.get(0).role());
        assertEquals(Role.ASSISTANT, messages.get(1).role());
        assertEquals(Role.USER, messages.get(2).role());
    }

    @Test
    @DisplayName("Builder preserves message order")
    void builderPreservesMessageOrder() {
        ChatRequest request = ChatRequest.builder()
            .messages(List.of(
                Message.user("A"),
                Message.assistant("B")
            ))
            .addMessage(Message.user("C"))
            .build();

        assertEquals("A", request.messages().get(0).getText());
        assertEquals("B", request.messages().get(1).getText());
        assertEquals("C", request.messages().get(2).getText());
    }

    @Test
    @DisplayName("Messages are immutable")
    void messagesAreImmutable() {
        ChatRequest request = ChatRequest.builder()
            .userMessage("Test")
            .build();

        assertThrows(UnsupportedOperationException.class, () ->
            request.messages().add(Message.user("New"))
        );
    }

    @Test
    @DisplayName("Tools are immutable")
    void toolsAreImmutable() {
        ToolDefinition tool = ToolDefinition.builder("test").build();
        ChatRequest request = ChatRequest.builder()
            .addTool(tool)
            .build();

        assertThrows(UnsupportedOperationException.class, () ->
            request.tools().add(tool)
        );
    }

    @Test
    @DisplayName("ThinkingConfig disabled by default")
    void thinkingDisabledByDefault() {
        ThinkingConfig config = ThinkingConfig.disabled();

        assertFalse(config.enabled());
        assertEquals(0, config.budgetTokens());
    }

    @Test
    @DisplayName("ThinkingConfig enabled with budget")
    void thinkingEnabledWithBudget() {
        ThinkingConfig config = ThinkingConfig.enabled(5000);

        assertTrue(config.enabled());
        assertEquals(5000, config.budgetTokens());
    }
}
