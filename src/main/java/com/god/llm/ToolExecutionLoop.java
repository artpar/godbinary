package com.god.llm;

import com.god.llm.message.*;
import com.god.llm.tool.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Reusable tool execution loop for LLM adapters.
 * Handles the cycle of: LLM response -> tool execution -> LLM response.
 */
public class ToolExecutionLoop {
    private static final Logger log = LoggerFactory.getLogger(ToolExecutionLoop.class);

    private final ToolRegistry tools;
    private final int maxIterations;

    /**
     * Functional interface for the underlying LLM call.
     */
    @FunctionalInterface
    public interface LlmCaller {
        ChatResponse call(ChatRequest request, StreamHandler handler) throws LLMException;
    }

    public ToolExecutionLoop(ToolRegistry tools, int maxIterations) {
        this.tools = tools;
        this.maxIterations = maxIterations;
    }

    /**
     * Execute the tool loop until the LLM returns END_TURN or max iterations reached.
     *
     * @param initialRequest the initial chat request
     * @param llmCaller      function to call the LLM
     * @param handler        stream handler for live updates
     * @return the final response
     */
    public ChatResponse execute(ChatRequest initialRequest, LlmCaller llmCaller, StreamHandler handler) throws LLMException {
        List<Message> messages = new ArrayList<>(initialRequest.messages());
        ChatResponse lastResponse = null;
        int iterations = 0;

        while (iterations < maxIterations) {
            iterations++;

            // Build request with current message history
            ChatRequest iterRequest = ChatRequest.builder()
                .model(initialRequest.model())
                .maxTokens(initialRequest.maxTokens())
                .systemPrompt(initialRequest.systemPrompt())
                .temperature(initialRequest.temperature())
                .messages(messages)
                .tools(tools.getDefinitions())
                .thinking(initialRequest.thinking())
                .stream(initialRequest.stream())
                .build();

            // Call LLM
            lastResponse = llmCaller.call(iterRequest, handler);

            // Check if we're done (no tool calls)
            if (!lastResponse.hasToolCalls()) {
                log.debug("No tool calls, ending loop after {} iterations", iterations);
                break;
            }

            // Add assistant response to message history
            messages.add(responseToMessage(lastResponse));

            // Execute tools and collect results
            List<ContentBlock> toolResults = executeTools(lastResponse);

            // Add tool results as user message
            messages.add(new Message(Role.USER, toolResults));
        }

        if (iterations >= maxIterations) {
            log.warn("Reached max tool iterations ({})", maxIterations);
        }

        return lastResponse;
    }

    private List<ContentBlock> executeTools(ChatResponse response) {
        List<ContentBlock> results = new ArrayList<>();

        for (ContentBlock.ToolUse toolUse : response.getToolUses()) {
            ToolUse tu = new ToolUse(toolUse.id(), toolUse.name(), toolUse.input());
            ToolResult result = tools.execute(tu);

            results.add(new ContentBlock.ToolResult(
                result.toolUseId(),
                result.content(),
                result.isError()
            ));

            log.debug("Tool {} result: {}", toolUse.name(), result.isError() ? "ERROR" : "SUCCESS");
        }

        return results;
    }

    private Message responseToMessage(ChatResponse response) {
        return new Message(Role.ASSISTANT, response.content());
    }
}
