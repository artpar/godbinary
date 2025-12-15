package com.god.llm.message;

import java.util.Map;

/**
 * Content blocks in messages - can be text, tool use, tool result, or thinking.
 */
public sealed interface ContentBlock permits
    ContentBlock.Text,
    ContentBlock.ToolUse,
    ContentBlock.ToolResult,
    ContentBlock.Thinking {

    record Text(String text) implements ContentBlock {}

    record ToolUse(String id, String name, Map<String, Object> input) implements ContentBlock {}

    record ToolResult(String toolUseId, String content, boolean isError) implements ContentBlock {}

    record Thinking(String thinking) implements ContentBlock {}
}
