package com.god.llm;

import com.god.llm.message.*;
import com.god.llm.tool.*;

import java.util.*;

/**
 * Mock LLM adapter for testing.
 * Allows queuing responses and capturing requests for verification.
 */
public class MockLLMAdapter implements LLMAdapter {

    private final Queue<ChatResponse> queuedResponses = new LinkedList<>();
    private final List<ChatRequest> receivedRequests = new ArrayList<>();
    private final Map<String, ToolResult> toolResults = new HashMap<>();

    private boolean simulateStreaming = false;
    private int streamDelayMs = 0;
    private LLMException exceptionToThrow = null;

    // ================== Configuration ==================

    /**
     * Queue a response to be returned on the next chat call.
     */
    public MockLLMAdapter queueResponse(ChatResponse response) {
        queuedResponses.add(response);
        return this;
    }

    /**
     * Queue a simple text response.
     */
    public MockLLMAdapter queueTextResponse(String text) {
        return queueResponse(ChatResponse.builder()
            .id("mock-" + UUID.randomUUID())
            .model("mock-model")
            .addText(text)
            .stopReason(StopReason.END_TURN)
            .usage(new Usage(100, 50, 0))
            .build());
    }

    /**
     * Queue a tool use response.
     */
    public MockLLMAdapter queueToolUseResponse(String toolId, String toolName, Map<String, Object> input) {
        return queueResponse(ChatResponse.builder()
            .id("mock-" + UUID.randomUUID())
            .model("mock-model")
            .addToolUse(toolId, toolName, input)
            .stopReason(StopReason.TOOL_USE)
            .usage(new Usage(100, 50, 0))
            .build());
    }

    /**
     * Set an exception to throw on next call.
     */
    public MockLLMAdapter throwException(LLMException e) {
        this.exceptionToThrow = e;
        return this;
    }

    /**
     * Enable streaming simulation.
     */
    public MockLLMAdapter simulateStreaming(boolean enabled, int delayMs) {
        this.simulateStreaming = enabled;
        this.streamDelayMs = delayMs;
        return this;
    }

    /**
     * Pre-register a tool result for automatic tool execution.
     */
    public MockLLMAdapter registerToolResult(String toolName, ToolResult result) {
        this.toolResults.put(toolName, result);
        return this;
    }

    // ================== Verification ==================

    /**
     * Get all requests received by this adapter.
     */
    public List<ChatRequest> getReceivedRequests() {
        return new ArrayList<>(receivedRequests);
    }

    /**
     * Get the last request received.
     */
    public ChatRequest getLastRequest() {
        return receivedRequests.isEmpty() ? null : receivedRequests.get(receivedRequests.size() - 1);
    }

    /**
     * Get the number of requests received.
     */
    public int getRequestCount() {
        return receivedRequests.size();
    }

    /**
     * Clear all state.
     */
    public void reset() {
        queuedResponses.clear();
        receivedRequests.clear();
        toolResults.clear();
        exceptionToThrow = null;
        simulateStreaming = false;
        streamDelayMs = 0;
    }

    // ================== LLMAdapter Implementation ==================

    @Override
    public ChatResponse chat(ChatRequest request) throws LLMException {
        return chatStream(request, StreamHandler.NOOP);
    }

    @Override
    public ChatResponse chatStream(ChatRequest request, StreamHandler handler) throws LLMException {
        receivedRequests.add(request);

        if (exceptionToThrow != null) {
            LLMException e = exceptionToThrow;
            exceptionToThrow = null;
            handler.onError(e);
            throw e;
        }

        ChatResponse response = queuedResponses.poll();
        if (response == null) {
            response = ChatResponse.builder()
                .id("mock-default")
                .model("mock-model")
                .addText("Default mock response")
                .stopReason(StopReason.END_TURN)
                .usage(new Usage(10, 10, 0))
                .build();
        }

        // Simulate streaming if enabled
        if (simulateStreaming && request.stream()) {
            simulateStreamingResponse(response, handler);
        } else {
            // Non-streaming: just call handlers
            handler.onStart(response.id());
            for (ContentBlock block : response.content()) {
                notifyHandler(handler, block);
            }
            handler.onComplete(response);
        }

        return response;
    }

    @Override
    public ChatResponse chatWithTools(ChatRequest request, ToolRegistry tools) throws LLMException {
        return chatStreamWithTools(request, tools, StreamHandler.NOOP);
    }

    @Override
    public ChatResponse chatStreamWithTools(ChatRequest request, ToolRegistry tools, StreamHandler handler) throws LLMException {
        ToolExecutionLoop loop = new ToolExecutionLoop(tools, 10);
        return loop.execute(request, this::chatStream, handler);
    }

    @Override
    public void close() {
        // Nothing to close
    }

    // ================== Helpers ==================

    private void simulateStreamingResponse(ChatResponse response, StreamHandler handler) {
        handler.onStart(response.id());

        for (ContentBlock block : response.content()) {
            if (block instanceof ContentBlock.Text t) {
                // Stream text character by character
                for (char c : t.text().toCharArray()) {
                    handler.onTextDelta(String.valueOf(c));
                    if (streamDelayMs > 0) {
                        sleep(streamDelayMs);
                    }
                }
            } else if (block instanceof ContentBlock.ToolUse tu) {
                handler.onToolUseStart(tu.id(), tu.name());
                handler.onToolUseEnd(tu.id(), tu.name(), tu.input());
            } else if (block instanceof ContentBlock.Thinking th) {
                handler.onThinkingDelta(th.thinking());
            }
        }

        handler.onComplete(response);
    }

    private void notifyHandler(StreamHandler handler, ContentBlock block) {
        if (block instanceof ContentBlock.Text t) {
            handler.onTextDelta(t.text());
        } else if (block instanceof ContentBlock.ToolUse tu) {
            handler.onToolUseStart(tu.id(), tu.name());
            handler.onToolUseEnd(tu.id(), tu.name(), tu.input());
        } else if (block instanceof ContentBlock.Thinking th) {
            handler.onThinkingDelta(th.thinking());
        }
    }

    private void sleep(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
