package com.god.llm.tool;

import java.util.List;

/**
 * Definition of a tool that the LLM can call.
 */
public record ToolDefinition(
    String name,
    String description,
    JsonSchema inputSchema
) {
    public static Builder builder(String name) {
        return new Builder(name);
    }

    public static class Builder {
        private final String name;
        private String description = "";
        private final JsonSchema.Builder schemaBuilder = JsonSchema.builder();

        public Builder(String name) {
            this.name = name;
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder property(String propName, String type, String propDescription) {
            this.schemaBuilder.property(propName, type, propDescription);
            return this;
        }

        public Builder enumProperty(String propName, String propDescription, String... values) {
            this.schemaBuilder.property(propName, "string", propDescription, List.of(values));
            return this;
        }

        public Builder required(String... names) {
            this.schemaBuilder.required(names);
            return this;
        }

        public ToolDefinition build() {
            return new ToolDefinition(name, description, schemaBuilder.build());
        }
    }
}
