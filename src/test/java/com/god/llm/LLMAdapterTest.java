package com.god.llm;

import com.god.llm.message.*;
import com.god.llm.tool.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("LLMAdapter Interface Tests")
class LLMAdapterTest {

    private MockLLMAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new MockLLMAdapter();
    }

    @Test
    @DisplayName("Simple chat returns response")
    void simpleChatReturnsResponse() {
        adapter.queueTextResponse("Hello there!");

        ChatRequest request = ChatRequest.builder()
            .userMessage("Hi!")
            .build();

        ChatResponse response = adapter.chat(request);

        assertEquals("Hello there!", response.getText());
        assertEquals(1, adapter.getRequestCount());
    }

    @Test
    @DisplayName("Request is captured correctly")
    void requestIsCapturedCorrectly() {
        adapter.queueTextResponse("Response");

        ChatRequest request = ChatRequest.builder()
            .model("test-model")
            .maxTokens(1000)
            .systemPrompt("Be helpful")
            .userMessage("Question")
            .build();

        adapter.chat(request);

        ChatRequest captured = adapter.getLastRequest();
        assertEquals("test-model", captured.model());
        assertEquals(1000, captured.maxTokens());
        assertEquals("Be helpful", captured.systemPrompt());
        assertEquals(1, captured.messages().size());
        assertEquals("Question", captured.messages().get(0).getText());
    }

    @Test
    @DisplayName("Multiple requests are captured")
    void multipleRequestsCaptured() {
        adapter.queueTextResponse("1");
        adapter.queueTextResponse("2");
        adapter.queueTextResponse("3");

        adapter.chat(ChatRequest.builder().userMessage("a").build());
        adapter.chat(ChatRequest.builder().userMessage("b").build());
        adapter.chat(ChatRequest.builder().userMessage("c").build());

        assertEquals(3, adapter.getRequestCount());
        var requests = adapter.getReceivedRequests();
        assertEquals("a", requests.get(0).messages().get(0).getText());
        assertEquals("b", requests.get(1).messages().get(0).getText());
        assertEquals("c", requests.get(2).messages().get(0).getText());
    }

    @Test
    @DisplayName("Exception is thrown when configured")
    void exceptionIsThrownWhenConfigured() {
        adapter.throwException(new LLMException(429, "rate_limit_error", "Rate limited"));

        ChatRequest request = ChatRequest.builder()
            .userMessage("Test")
            .build();

        LLMException ex = assertThrows(LLMException.class, () -> adapter.chat(request));
        assertEquals(429, ex.getStatusCode());
        assertTrue(ex.isRateLimited());
        assertTrue(ex.isRetryable());
    }

    @Test
    @DisplayName("Default response when queue is empty")
    void defaultResponseWhenQueueEmpty() {
        ChatRequest request = ChatRequest.builder()
            .userMessage("Test")
            .build();

        ChatResponse response = adapter.chat(request);

        assertNotNull(response);
        assertEquals("Default mock response", response.getText());
    }

    @Test
    @DisplayName("Reset clears all state")
    void resetClearsAllState() {
        adapter.queueTextResponse("queued");
        adapter.chat(ChatRequest.builder().userMessage("test").build());

        adapter.reset();

        assertEquals(0, adapter.getRequestCount());
        // Queue should be empty, so default response
        ChatResponse response = adapter.chat(ChatRequest.builder().userMessage("test").build());
        assertEquals("Default mock response", response.getText());
    }

    @Test
    @DisplayName("Streaming handler receives deltas")
    void streamingHandlerReceivesDeltas() {
        adapter.queueTextResponse("Hello world")
            .simulateStreaming(true, 0);

        List<String> deltas = new ArrayList<>();
        StreamHandler handler = new StreamHandler() {
            @Override
            public void onTextDelta(String text) {
                deltas.add(text);
            }
        };

        ChatRequest request = ChatRequest.builder()
            .userMessage("Test")
            .stream(true)
            .build();

        adapter.chatStream(request, handler);

        // Each character should be a separate delta
        assertEquals(11, deltas.size()); // "Hello world" = 11 chars
        assertEquals("H", deltas.get(0));
        assertEquals("e", deltas.get(1));
    }

    @Test
    @DisplayName("Tool execution loop works")
    void toolExecutionLoopWorks() {
        // First response: tool use
        adapter.queueToolUseResponse("tool-1", "get_weather", Map.of("city", "NYC"));
        // Second response: final answer
        adapter.queueTextResponse("The weather in NYC is sunny!");

        DefaultToolRegistry tools = new DefaultToolRegistry();
        tools.register(
            ToolDefinition.builder("get_weather")
                .property("city", "string", "City name")
                .build(),
            tu -> ToolResult.success(tu.id(), "Sunny, 72°F")
        );

        ChatRequest request = ChatRequest.builder()
            .userMessage("What's the weather in NYC?")
            .build();

        ChatResponse response = adapter.chatWithTools(request, tools);

        assertEquals("The weather in NYC is sunny!", response.getText());
        // Should have made 2 requests
        assertEquals(2, adapter.getRequestCount());
    }

    @Test
    @DisplayName("Multi-turn tool conversation")
    void multiTurnToolConversation() {
        // First: tool use
        adapter.queueToolUseResponse("t1", "search", Map.of("q", "test"));
        // Second: another tool use
        adapter.queueToolUseResponse("t2", "calculate", Map.of("x", 5));
        // Third: final response
        adapter.queueTextResponse("Done!");

        AtomicInteger toolCalls = new AtomicInteger(0);

        DefaultToolRegistry tools = new DefaultToolRegistry();
        tools.register(
            ToolDefinition.builder("search").build(),
            tu -> {
                toolCalls.incrementAndGet();
                return ToolResult.success(tu.id(), "search result");
            }
        );
        tools.register(
            ToolDefinition.builder("calculate").build(),
            tu -> {
                toolCalls.incrementAndGet();
                return ToolResult.success(tu.id(), "calc result");
            }
        );

        ChatRequest request = ChatRequest.builder()
            .userMessage("Do stuff")
            .build();

        ChatResponse response = adapter.chatWithTools(request, tools);

        assertEquals("Done!", response.getText());
        assertEquals(2, toolCalls.get());
        assertEquals(3, adapter.getRequestCount());
    }

    @Test
    @DisplayName("Stream handler receives all event types")
    void streamHandlerReceivesAllEventTypes() {
        ChatResponse toolResponse = ChatResponse.builder()
            .id("msg-1")
            .addThinking("Let me think...")
            .addText("Here's my thought")
            .addToolUse("tool-1", "search", Map.of("q", "test"))
            .stopReason(StopReason.TOOL_USE)
            .usage(new Usage(100, 50, 20))
            .build();

        adapter.queueResponse(toolResponse);

        List<String> events = new ArrayList<>();
        StreamHandler handler = new StreamHandler() {
            @Override
            public void onStart(String messageId) {
                events.add("start:" + messageId);
            }
            @Override
            public void onThinkingDelta(String thinking) {
                events.add("thinking:" + thinking);
            }
            @Override
            public void onTextDelta(String text) {
                events.add("text:" + text);
            }
            @Override
            public void onToolUseStart(String toolId, String toolName) {
                events.add("tool_start:" + toolName);
            }
            @Override
            public void onToolUseEnd(String toolId, String toolName, Map<String, Object> input) {
                events.add("tool_end:" + toolName);
            }
            @Override
            public void onComplete(ChatResponse response) {
                events.add("complete");
            }
        };

        adapter.chatStream(
            ChatRequest.builder().userMessage("test").build(),
            handler
        );

        assertTrue(events.contains("start:msg-1"));
        assertTrue(events.contains("thinking:Let me think..."));
        assertTrue(events.contains("text:Here's my thought"));
        assertTrue(events.contains("tool_start:search"));
        assertTrue(events.contains("tool_end:search"));
        assertTrue(events.contains("complete"));
    }

    @Test
    @DisplayName("Error handler is called on exception")
    void errorHandlerIsCalledOnException() {
        adapter.throwException(new LLMException("Test error"));

        List<Exception> errors = new ArrayList<>();
        StreamHandler handler = new StreamHandler() {
            @Override
            public void onError(Exception error) {
                errors.add(error);
            }
        };

        assertThrows(LLMException.class, () ->
            adapter.chatStream(
                ChatRequest.builder().userMessage("test").build(),
                handler
            )
        );

        assertEquals(1, errors.size());
        assertEquals("Test error", errors.get(0).getMessage());
    }
}
