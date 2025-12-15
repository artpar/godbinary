package com.god.llm.message;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Response from the LLM.
 */
public record ChatResponse(
    String id,
    List<ContentBlock> content,
    StopReason stopReason,
    Usage usage,
    String model
) {
    /**
     * Get all text content concatenated.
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

    /**
     * Get extended thinking content if present.
     */
    public String getThinking() {
        StringBuilder sb = new StringBuilder();
        for (ContentBlock block : content) {
            if (block instanceof ContentBlock.Thinking t) {
                if (!sb.isEmpty()) sb.append("\n");
                sb.append(t.thinking());
            }
        }
        return sb.toString();
    }

    /**
     * Get all tool use blocks.
     */
    public List<ContentBlock.ToolUse> getToolUses() {
        List<ContentBlock.ToolUse> toolUses = new ArrayList<>();
        for (ContentBlock block : content) {
            if (block instanceof ContentBlock.ToolUse tu) {
                toolUses.add(tu);
            }
        }
        return toolUses;
    }

    /**
     * Check if the response contains tool calls.
     */
    public boolean hasToolCalls() {
        return stopReason == StopReason.TOOL_USE || !getToolUses().isEmpty();
    }

    /**
     * Builder for constructing responses (used in streaming).
     */
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String id;
        private List<ContentBlock> content = new ArrayList<>();
        private StopReason stopReason;
        private Usage usage;
        private String model;

        public Builder id(String id) {
            this.id = id;
            return this;
        }

        public Builder addContent(ContentBlock block) {
            this.content.add(block);
            return this;
        }

        public Builder addText(String text) {
            this.content.add(new ContentBlock.Text(text));
            return this;
        }

        public Builder addToolUse(String id, String name, Map<String, Object> input) {
            this.content.add(new ContentBlock.ToolUse(id, name, input));
            return this;
        }

        public Builder addThinking(String thinking) {
            this.content.add(new ContentBlock.Thinking(thinking));
            return this;
        }

        public Builder stopReason(StopReason stopReason) {
            this.stopReason = stopReason;
            return this;
        }

        public Builder usage(Usage usage) {
            this.usage = usage;
            return this;
        }

        public Builder model(String model) {
            this.model = model;
            return this;
        }

        public ChatResponse build() {
            return new ChatResponse(id, List.copyOf(content), stopReason, usage, model);
        }
    }
}
