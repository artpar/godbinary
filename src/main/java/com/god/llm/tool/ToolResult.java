package com.god.llm.tool;

/**
 * Result of executing a tool.
 */
public record ToolResult(
    String toolUseId,
    String content,
    boolean isError
) {
    /**
     * Create a successful result.
     */
    public static ToolResult success(String toolUseId, String content) {
        return new ToolResult(toolUseId, content, false);
    }

    /**
     * Create a successful result with an object (converted to string).
     */
    public static ToolResult success(String toolUseId, Object content) {
        return new ToolResult(toolUseId, String.valueOf(content), false);
    }

    /**
     * Create an error result.
     */
    public static ToolResult error(String toolUseId, String error) {
        return new ToolResult(toolUseId, error, true);
    }

    /**
     * Create an error result from an exception.
     */
    public static ToolResult error(String toolUseId, Exception e) {
        return new ToolResult(toolUseId, e.getClass().getSimpleName() + ": " + e.getMessage(), true);
    }
}
