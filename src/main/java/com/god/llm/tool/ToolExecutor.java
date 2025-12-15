package com.god.llm.tool;

/**
 * Functional interface for executing a tool.
 */
@FunctionalInterface
public interface ToolExecutor {
    /**
     * Execute the tool with the given input.
     *
     * @param toolUse The tool use request from the model
     * @return The result to send back to the model
     */
    ToolResult execute(ToolUse toolUse);
}
