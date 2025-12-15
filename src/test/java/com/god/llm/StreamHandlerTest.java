package com.god.llm;

import com.god.llm.message.ChatResponse;
import com.god.llm.message.StopReason;
import com.god.llm.message.Usage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("StreamHandler Tests")
class StreamHandlerTest {

    @Test
    @DisplayName("NOOP handler does nothing")
    void noopHandlerDoesNothing() {
        StreamHandler noop = StreamHandler.NOOP;

        // All these should not throw
        assertDoesNotThrow(() -> {
            noop.onStart("msg-1");
            noop.onTextDelta("text");
            noop.onThinkingDelta("thinking");
            noop.onToolUseStart("id", "name");
            noop.onToolInputDelta("id", "{}");
            noop.onToolUseEnd("id", "name", Map.of());
            noop.onComplete(ChatResponse.builder().id("x").build());
            noop.onError(new RuntimeException());
        });
    }

    @Test
    @DisplayName("Default interface methods do nothing")
    void defaultMethodsDoNothing() {
        StreamHandler handler = new StreamHandler() {};

        // All default methods should not throw
        assertDoesNotThrow(() -> {
            handler.onStart("msg-1");
            handler.onTextDelta("text");
            handler.onThinkingDelta("thinking");
            handler.onToolUseStart("id", "name");
            handler.onToolInputDelta("id", "{}");
            handler.onToolUseEnd("id", "name", Map.of());
            handler.onComplete(ChatResponse.builder().id("x").build());
            handler.onError(new RuntimeException());
        });
    }

    @Test
    @DisplayName("Printing handler prints text")
    void printingHandlerPrintsText() {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        PrintStream originalOut = System.out;
        System.setOut(new PrintStream(baos));

        try {
            StreamHandler handler = StreamHandler.printingHandler();

            handler.onTextDelta("Hello");
            handler.onTextDelta(" ");
            handler.onTextDelta("World");
            handler.onComplete(ChatResponse.builder().id("x").build());

            String output = baos.toString();
            assertTrue(output.contains("Hello World"));
        } finally {
            System.setOut(originalOut);
        }
    }

    @Test
    @DisplayName("Custom handler captures all events")
    void customHandlerCapturesAllEvents() {
        List<String> events = new ArrayList<>();

        StreamHandler handler = new StreamHandler() {
            @Override
            public void onStart(String messageId) {
                events.add("START:" + messageId);
            }

            @Override
            public void onTextDelta(String text) {
                events.add("TEXT:" + text);
            }

            @Override
            public void onThinkingDelta(String thinking) {
                events.add("THINKING:" + thinking);
            }

            @Override
            public void onToolUseStart(String toolId, String toolName) {
                events.add("TOOL_START:" + toolId + ":" + toolName);
            }

            @Override
            public void onToolInputDelta(String toolId, String jsonDelta) {
                events.add("TOOL_INPUT:" + toolId + ":" + jsonDelta);
            }

            @Override
            public void onToolUseEnd(String toolId, String toolName, Map<String, Object> input) {
                events.add("TOOL_END:" + toolId + ":" + toolName);
            }

            @Override
            public void onComplete(ChatResponse response) {
                events.add("COMPLETE:" + response.id());
            }

            @Override
            public void onError(Exception error) {
                events.add("ERROR:" + error.getMessage());
            }
        };

        // Simulate a stream
        handler.onStart("msg-123");
        handler.onThinkingDelta("Let me think...");
        handler.onTextDelta("Here's ");
        handler.onTextDelta("my answer");
        handler.onToolUseStart("tool-1", "search");
        handler.onToolInputDelta("tool-1", "{\"q\":");
        handler.onToolInputDelta("tool-1", "\"test\"}");
        handler.onToolUseEnd("tool-1", "search", Map.of("q", "test"));
        handler.onComplete(ChatResponse.builder()
            .id("msg-123")
            .addText("Here's my answer")
            .build());

        assertEquals(9, events.size());
        assertEquals("START:msg-123", events.get(0));
        assertEquals("THINKING:Let me think...", events.get(1));
        assertEquals("TEXT:Here's ", events.get(2));
        assertEquals("TEXT:my answer", events.get(3));
        assertEquals("TOOL_START:tool-1:search", events.get(4));
        assertEquals("TOOL_INPUT:tool-1:{\"q\":", events.get(5));
        assertEquals("TOOL_INPUT:tool-1:\"test\"}", events.get(6));
        assertEquals("TOOL_END:tool-1:search", events.get(7));
        assertEquals("COMPLETE:msg-123", events.get(8));
    }

    @Test
    @DisplayName("Error handler receives exception")
    void errorHandlerReceivesException() {
        Exception[] captured = new Exception[1];

        StreamHandler handler = new StreamHandler() {
            @Override
            public void onError(Exception error) {
                captured[0] = error;
            }
        };

        RuntimeException error = new RuntimeException("Test error");
        handler.onError(error);

        assertSame(error, captured[0]);
    }

    @Test
    @DisplayName("Accumulating handler collects full text")
    void accumulatingHandlerCollectsFullText() {
        StringBuilder accumulated = new StringBuilder();

        StreamHandler handler = new StreamHandler() {
            @Override
            public void onTextDelta(String text) {
                accumulated.append(text);
            }
        };

        handler.onTextDelta("The ");
        handler.onTextDelta("quick ");
        handler.onTextDelta("brown ");
        handler.onTextDelta("fox");

        assertEquals("The quick brown fox", accumulated.toString());
    }

    @Test
    @DisplayName("Handler can track tool input JSON")
    void handlerCanTrackToolInputJson() {
        StringBuilder jsonBuilder = new StringBuilder();

        StreamHandler handler = new StreamHandler() {
            @Override
            public void onToolInputDelta(String toolId, String jsonDelta) {
                jsonBuilder.append(jsonDelta);
            }
        };

        // Simulate partial JSON deltas
        handler.onToolInputDelta("tool-1", "{");
        handler.onToolInputDelta("tool-1", "\"name\":");
        handler.onToolInputDelta("tool-1", "\"value\"");
        handler.onToolInputDelta("tool-1", "}");

        assertEquals("{\"name\":\"value\"}", jsonBuilder.toString());
    }

    @Test
    @DisplayName("Complete event provides full response")
    void completeEventProvidesFullResponse() {
        ChatResponse[] capturedResponse = new ChatResponse[1];

        StreamHandler handler = new StreamHandler() {
            @Override
            public void onComplete(ChatResponse response) {
                capturedResponse[0] = response;
            }
        };

        ChatResponse response = ChatResponse.builder()
            .id("msg-final")
            .model("test-model")
            .addText("Complete response")
            .stopReason(StopReason.END_TURN)
            .usage(new Usage(100, 50, 0))
            .build();

        handler.onComplete(response);

        assertNotNull(capturedResponse[0]);
        assertEquals("msg-final", capturedResponse[0].id());
        assertEquals("test-model", capturedResponse[0].model());
        assertEquals("Complete response", capturedResponse[0].getText());
    }
}
