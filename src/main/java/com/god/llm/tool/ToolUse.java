package com.god.llm.tool;

import java.util.Map;

/**
 * A tool call from the model.
 */
public record ToolUse(
    String id,
    String name,
    Map<String, Object> input
) {
    /**
     * Get an input parameter as a string.
     */
    public String getString(String key) {
        Object value = input.get(key);
        return value != null ? value.toString() : null;
    }

    /**
     * Get an input parameter as an integer.
     */
    public Integer getInt(String key) {
        Object value = input.get(key);
        if (value instanceof Number n) {
            return n.intValue();
        }
        if (value instanceof String s) {
            return Integer.parseInt(s);
        }
        return null;
    }

    /**
     * Get an input parameter as a boolean.
     */
    public Boolean getBoolean(String key) {
        Object value = input.get(key);
        if (value instanceof Boolean b) {
            return b;
        }
        if (value instanceof String s) {
            return Boolean.parseBoolean(s);
        }
        return null;
    }
}
