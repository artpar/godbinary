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

@DisplayName("ToolExecutionLoop Tests")
class ToolExecutionLoopTest {

    private DefaultToolRegistry tools;
    private List<ChatRequest> capturedRequests;
    private List<ChatResponse> queuedResponses;

    @BeforeEach
    void setUp() {
        tools = new DefaultToolRegistry();
        capturedRequests = new ArrayList<>();
        queuedResponses = new ArrayList<>();
    }

    private ChatResponse mockLlmCall(ChatRequest request, StreamHandler handler) {
        capturedRequests.add(request);
        if (queuedResponses.isEmpty()) {
            return ChatResponse.builder()
                .id("default")
                .addText("Default response")
                .stopReason(StopReason.END_TURN)
                .build();
        }
        return queuedResponses.remove(0);
    }

    @Test
    @DisplayName("No tool calls returns immediately")
    void noToolCallsReturnsImmediately() {
        queuedResponses.add(ChatResponse.builder()
            .id("msg-1")
            .addText("Hello!")
            .stopReason(StopReason.END_TURN)
            .build());

        ChatRequest request = ChatRequest.builder()
            .userMessage("Hi")
            .build();

        ToolExecutionLoop loop = new ToolExecutionLoop(tools, 10);
        ChatResponse response = loop.execute(request, this::mockLlmCall, StreamHandler.NOOP);

        assertEquals("Hello!", response.getText());
        assertEquals(1, capturedRequests.size());
    }

    @Test
    @DisplayName("Single tool call executes and continues")
    void singleToolCallExecutesAndContinues() {
        AtomicInteger toolCalls = new AtomicInteger(0);
        tools.register(
            ToolDefinition.builder("get_time").build(),
            tu -> {
                toolCalls.incrementAndGet();
                return ToolResult.success(tu.id(), "12:00 PM");
            }
        );

        queuedResponses.add(ChatResponse.builder()
            .id("msg-1")
            .addToolUse("tool-1", "get_time", Map.of())
            .stopReason(StopReason.TOOL_USE)
            .build());
        queuedResponses.add(ChatResponse.builder()
            .id("msg-2")
            .addText("The time is 12:00 PM")
            .stopReason(StopReason.END_TURN)
            .build());

        ChatRequest request = ChatRequest.builder()
            .userMessage("What time is it?")
            .build();

        ToolExecutionLoop loop = new ToolExecutionLoop(tools, 10);
        ChatResponse response = loop.execute(request, this::mockLlmCall, StreamHandler.NOOP);

        assertEquals("The time is 12:00 PM", response.getText());
        assertEquals(1, toolCalls.get());
        assertEquals(2, capturedRequests.size());
    }

    @Test
    @DisplayName("Multiple sequential tool calls")
    void multipleSequentialToolCalls() {
        AtomicInteger toolCalls = new AtomicInteger(0);
        tools.register(
            ToolDefinition.builder("step1").build(),
            tu -> {
                toolCalls.incrementAndGet();
                return ToolResult.success(tu.id(), "step1 done");
            }
        );
        tools.register(
            ToolDefinition.builder("step2").build(),
            tu -> {
                toolCalls.incrementAndGet();
                return ToolResult.success(tu.id(), "step2 done");
            }
        );

        queuedResponses.add(ChatResponse.builder()
            .id("msg-1")
            .addToolUse("t1", "step1", Map.of())
            .stopReason(StopReason.TOOL_USE)
            .build());
        queuedResponses.add(ChatResponse.builder()
            .id("msg-2")
            .addToolUse("t2", "step2", Map.of())
            .stopReason(StopReason.TOOL_USE)
            .build());
        queuedResponses.add(ChatResponse.builder()
            .id("msg-3")
            .addText("All done!")
            .stopReason(StopReason.END_TURN)
            .build());

        ChatRequest request = ChatRequest.builder()
            .userMessage("Do both steps")
            .build();

        ToolExecutionLoop loop = new ToolExecutionLoop(tools, 10);
        ChatResponse response = loop.execute(request, this::mockLlmCall, StreamHandler.NOOP);

        assertEquals("All done!", response.getText());
        assertEquals(2, toolCalls.get());
        assertEquals(3, capturedRequests.size());
    }

    @Test
    @DisplayName("Parallel tool calls in single response")
    void parallelToolCallsInSingleResponse() {
        AtomicInteger toolCalls = new AtomicInteger(0);
        tools.register(
            ToolDefinition.builder("tool_a").build(),
            tu -> {
                toolCalls.incrementAndGet();
                return ToolResult.success(tu.id(), "result_a");
            }
        );
        tools.register(
            ToolDefinition.builder("tool_b").build(),
            tu -> {
                toolCalls.incrementAndGet();
                return ToolResult.success(tu.id(), "result_b");
            }
        );

        // Single response with multiple tool uses
        queuedResponses.add(ChatResponse.builder()
            .id("msg-1")
            .addToolUse("t1", "tool_a", Map.of())
            .addToolUse("t2", "tool_b", Map.of())
            .stopReason(StopReason.TOOL_USE)
            .build());
        queuedResponses.add(ChatResponse.builder()
            .id("msg-2")
            .addText("Both tools executed!")
            .stopReason(StopReason.END_TURN)
            .build());

        ChatRequest request = ChatRequest.builder()
            .userMessage("Run both")
            .build();

        ToolExecutionLoop loop = new ToolExecutionLoop(tools, 10);
        ChatResponse response = loop.execute(request, this::mockLlmCall, StreamHandler.NOOP);

        assertEquals("Both tools executed!", response.getText());
        assertEquals(2, toolCalls.get());
        assertEquals(2, capturedRequests.size());

        // Second request should have tool results
        ChatRequest secondReq = capturedRequests.get(1);
        assertEquals(3, secondReq.messages().size()); // user, assistant (tool_use), user (tool_results)
    }

    @Test
    @DisplayName("Max iterations limit is enforced")
    void maxIterationsLimitEnforced() {
        tools.register(
            ToolDefinition.builder("infinite_loop").build(),
            tu -> ToolResult.success(tu.id(), "continue")
        );

        // Always return tool use
        for (int i = 0; i < 15; i++) {
            queuedResponses.add(ChatResponse.builder()
                .id("msg-" + i)
                .addToolUse("t" + i, "infinite_loop", Map.of())
                .stopReason(StopReason.TOOL_USE)
                .build());
        }

        ChatRequest request = ChatRequest.builder()
            .userMessage("Loop forever")
            .build();

        ToolExecutionLoop loop = new ToolExecutionLoop(tools, 5);
        ChatResponse response = loop.execute(request, this::mockLlmCall, StreamHandler.NOOP);

        // Should stop at 5 iterations
        assertEquals(5, capturedRequests.size());
    }

    @Test
    @DisplayName("Tool error is passed to LLM")
    void toolErrorIsPassedToLlm() {
        tools.register(
            ToolDefinition.builder("failing_tool").build(),
            tu -> ToolResult.error(tu.id(), new RuntimeException("Something went wrong"))
        );

        queuedResponses.add(ChatResponse.builder()
            .id("msg-1")
            .addToolUse("t1", "failing_tool", Map.of())
            .stopReason(StopReason.TOOL_USE)
            .build());
        queuedResponses.add(ChatResponse.builder()
            .id("msg-2")
            .addText("I encountered an error")
            .stopReason(StopReason.END_TURN)
            .build());

        ChatRequest request = ChatRequest.builder()
            .userMessage("Try the failing tool")
            .build();

        ToolExecutionLoop loop = new ToolExecutionLoop(tools, 10);
        ChatResponse response = loop.execute(request, this::mockLlmCall, StreamHandler.NOOP);

        assertEquals("I encountered an error", response.getText());

        // Check that error was passed in tool result
        ChatRequest secondReq = capturedRequests.get(1);
        Message toolResultMsg = secondReq.messages().get(2);
        ContentBlock.ToolResult tr = (ContentBlock.ToolResult) toolResultMsg.content().get(0);
        assertTrue(tr.isError());
        assertTrue(tr.content().contains("Something went wrong"));
    }

    @Test
    @DisplayName("Messages accumulate correctly through iterations")
    void messagesAccumulateCorrectly() {
        tools.register(
            ToolDefinition.builder("test").build(),
            tu -> ToolResult.success(tu.id(), "result")
        );

        queuedResponses.add(ChatResponse.builder()
            .id("msg-1")
            .addText("Let me check...")
            .addToolUse("t1", "test", Map.of("key", "value"))
            .stopReason(StopReason.TOOL_USE)
            .build());
        queuedResponses.add(ChatResponse.builder()
            .id("msg-2")
            .addText("Done!")
            .stopReason(StopReason.END_TURN)
            .build());

        ChatRequest request = ChatRequest.builder()
            .userMessage("Do something")
            .build();

        ToolExecutionLoop loop = new ToolExecutionLoop(tools, 10);
        loop.execute(request, this::mockLlmCall, StreamHandler.NOOP);

        // Second request should have accumulated messages
        ChatRequest secondReq = capturedRequests.get(1);
        List<Message> msgs = secondReq.messages();

        assertEquals(3, msgs.size());
        assertEquals(Role.USER, msgs.get(0).role());
        assertEquals(Role.ASSISTANT, msgs.get(1).role());
        assertEquals(Role.USER, msgs.get(2).role()); // tool results

        // Assistant message should have both text and tool_use
        List<ContentBlock> assistantContent = msgs.get(1).content();
        assertEquals(2, assistantContent.size());
        assertTrue(assistantContent.get(0) instanceof ContentBlock.Text);
        assertTrue(assistantContent.get(1) instanceof ContentBlock.ToolUse);
    }
}
