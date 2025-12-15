package com.god.llm.tool;

import java.util.List;

/**
 * Registry for tools that the LLM can call.
 */
public interface ToolRegistry {
    /**
     * Register a tool with its executor.
     */
    void register(ToolDefinition tool, ToolExecutor executor);

    /**
     * Get all registered tool definitions.
     */
    List<ToolDefinition> getDefinitions();

    /**
     * Execute a tool call.
     */
    ToolResult execute(ToolUse toolUse);

    /**
     * Check if a tool is registered.
     */
    boolean hasTool(String name);
}
