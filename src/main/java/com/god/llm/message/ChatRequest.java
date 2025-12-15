package com.god.llm.message;

import com.god.llm.tool.ToolDefinition;

import java.util.ArrayList;
import java.util.List;

/**
 * Request to send to the LLM.
 */
public record ChatRequest(
    List<Message> messages,
    String model,
    int maxTokens,
    String systemPrompt,
    Double temperature,
    List<ToolDefinition> tools,
    ThinkingConfig thinking,
    boolean stream
) {
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private List<Message> messages = new ArrayList<>();
        private String model = "claude-haiku-4-5-20241022";
        private int maxTokens = 4096;
        private String systemPrompt;
        private Double temperature;
        private List<ToolDefinition> tools = new ArrayList<>();
        private ThinkingConfig thinking = ThinkingConfig.disabled();
        private boolean stream = false;

        public Builder model(String model) {
            this.model = model;
            return this;
        }

        public Builder maxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
            return this;
        }

        public Builder systemPrompt(String systemPrompt) {
            this.systemPrompt = systemPrompt;
            return this;
        }

        public Builder temperature(Double temperature) {
            this.temperature = temperature;
            return this;
        }

        public Builder messages(List<Message> messages) {
            this.messages = new ArrayList<>(messages);
            return this;
        }

        public Builder addMessage(Message message) {
            this.messages.add(message);
            return this;
        }

        public Builder userMessage(String text) {
            return addMessage(Message.user(text));
        }

        public Builder assistantMessage(String text) {
            return addMessage(Message.assistant(text));
        }

        public Builder tools(List<ToolDefinition> tools) {
            this.tools = new ArrayList<>(tools);
            return this;
        }

        public Builder addTool(ToolDefinition tool) {
            this.tools.add(tool);
            return this;
        }

        public Builder thinking(ThinkingConfig thinking) {
            this.thinking = thinking;
            return this;
        }

        public Builder enableThinking(int budgetTokens) {
            this.thinking = ThinkingConfig.enabled(budgetTokens);
            return this;
        }

        public Builder stream(boolean stream) {
            this.stream = stream;
            return this;
        }

        public ChatRequest build() {
            return new ChatRequest(
                List.copyOf(messages),
                model,
                maxTokens,
                systemPrompt,
                temperature,
                List.copyOf(tools),
                thinking,
                stream
            );
        }
    }
}
