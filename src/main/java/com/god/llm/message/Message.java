package com.god.llm.message;

import java.util.List;
import java.util.Map;

/**
 * A message in the conversation.
 */
public record Message(
    Role role,
    List<ContentBlock> content
) {
    /**
     * Create a simple text message from the user.
     */
    public static Message user(String text) {
        return new Message(Role.USER, List.of(new ContentBlock.Text(text)));
    }

    /**
     * Create a simple text message from the assistant.
     */
    public static Message assistant(String text) {
        return new Message(Role.ASSISTANT, List.of(new ContentBlock.Text(text)));
    }

    /**
     * Create a tool result message from the user.
     */
    public static Message toolResult(String toolUseId, String content) {
        return new Message(Role.USER, List.of(new ContentBlock.ToolResult(toolUseId, content, false)));
    }

    /**
     * Create a tool error result message from the user.
     */
    public static Message toolError(String toolUseId, String error) {
        return new Message(Role.USER, List.of(new ContentBlock.ToolResult(toolUseId, error, true)));
    }

    /**
     * Create an assistant message with tool use.
     */
    public static Message toolUse(String id, String name, Map<String, Object> input) {
        return new Message(Role.ASSISTANT, List.of(new ContentBlock.ToolUse(id, name, input)));
    }

    /**
     * Get the text content of this message (concatenated if multiple text blocks).
     */
    public String getText() {
        StringBuilder sb = new StringBuilder();
        for (ContentBlock block : content) {
            if (block instanceof ContentBlock.Text t) {
                if (!sb.isEmpty()) sb.append("\n");
                sb.append(t.text());
            }
        }
        return sb.toString();
    }
}
