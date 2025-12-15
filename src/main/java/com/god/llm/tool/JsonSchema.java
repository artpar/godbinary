package com.god.llm.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON Schema for tool input validation.
 */
public record JsonSchema(
    String type,
    Map<String, PropertySchema> properties,
    List<String> required
) {
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String type = "object";
        private Map<String, PropertySchema> properties = new LinkedHashMap<>();
        private List<String> required = new ArrayList<>();

        public Builder type(String type) {
            this.type = type;
            return this;
        }

        public Builder property(String name, String type, String description) {
            this.properties.put(name, new PropertySchema(type, description, null));
            return this;
        }

        public Builder property(String name, String type, String description, List<String> enumValues) {
            this.properties.put(name, new PropertySchema(type, description, enumValues));
            return this;
        }

        public Builder required(String... names) {
            this.required.addAll(List.of(names));
            return this;
        }

        public JsonSchema build() {
            return new JsonSchema(type, Map.copyOf(properties), List.copyOf(required));
        }
    }

    public record PropertySchema(
        String type,
        String description,
        List<String> enumValues
    ) {}
}
