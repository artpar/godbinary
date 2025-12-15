package com.god.llm.tool;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Default implementation of ToolRegistry.
 */
public class DefaultToolRegistry implements ToolRegistry {
    private static final Logger log = LoggerFactory.getLogger(DefaultToolRegistry.class);

    private final Map<String, ToolDefinition> definitions = new LinkedHashMap<>();
    private final Map<String, ToolExecutor> executors = new LinkedHashMap<>();

    @Override
    public void register(ToolDefinition tool, ToolExecutor executor) {
        definitions.put(tool.name(), tool);
        executors.put(tool.name(), executor);
        log.debug("Registered tool: {}", tool.name());
    }

    @Override
    public List<ToolDefinition> getDefinitions() {
        return new ArrayList<>(definitions.values());
    }

    @Override
    public ToolResult execute(ToolUse toolUse) {
        String name = toolUse.name();
        ToolExecutor executor = executors.get(name);

        if (executor == null) {
            log.warn("Unknown tool: {}", name);
            return ToolResult.error(toolUse.id(), "Unknown tool: " + name);
        }

        try {
            log.debug("Executing tool: {} with input: {}", name, toolUse.input());
            ToolResult result = executor.execute(toolUse);
            log.debug("Tool {} result: {}", name, result.isError() ? "ERROR" : "SUCCESS");
            return result;
        } catch (Exception e) {
            log.error("Tool {} failed", name, e);
            return ToolResult.error(toolUse.id(), e);
        }
    }

    @Override
    public boolean hasTool(String name) {
        return definitions.containsKey(name);
    }
}
