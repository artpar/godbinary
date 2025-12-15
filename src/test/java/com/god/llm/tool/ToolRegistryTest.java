package com.god.llm.tool;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ToolRegistry Tests")
class ToolRegistryTest {

    private DefaultToolRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new DefaultToolRegistry();
    }

    @Test
    @DisplayName("Register and retrieve tool")
    void registerAndRetrieveTool() {
        ToolDefinition tool = ToolDefinition.builder("echo")
            .description("Echo input")
            .property("message", "string", "Message to echo")
            .build();

        registry.register(tool, tu -> ToolResult.success(tu.id(), tu.getString("message")));

        assertTrue(registry.hasTool("echo"));
        assertFalse(registry.hasTool("nonexistent"));

        var definitions = registry.getDefinitions();
        assertEquals(1, definitions.size());
        assertEquals("echo", definitions.get(0).name());
    }

    @Test
    @DisplayName("Execute tool successfully")
    void executeToolSuccessfully() {
        ToolDefinition tool = ToolDefinition.builder("add")
            .description("Add two numbers")
            .property("a", "number", "First number")
            .property("b", "number", "Second number")
            .build();

        registry.register(tool, tu -> {
            int a = tu.getInt("a");
            int b = tu.getInt("b");
            return ToolResult.success(tu.id(), String.valueOf(a + b));
        });

        ToolUse use = new ToolUse("call-1", "add", Map.of("a", 5, "b", 3));
        ToolResult result = registry.execute(use);

        assertFalse(result.isError());
        assertEquals("call-1", result.toolUseId());
        assertEquals("8", result.content());
    }

    @Test
    @DisplayName("Execute unknown tool returns error")
    void executeUnknownToolReturnsError() {
        ToolUse use = new ToolUse("call-1", "unknown", Map.of());
        ToolResult result = registry.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("Unknown tool"));
    }

    @Test
    @DisplayName("Execute tool that throws returns error")
    void executeToolThatThrowsReturnsError() {
        ToolDefinition tool = ToolDefinition.builder("fail")
            .description("Always fails")
            .build();

        registry.register(tool, tu -> {
            throw new RuntimeException("Intentional failure");
        });

        ToolUse use = new ToolUse("call-1", "fail", Map.of());
        ToolResult result = registry.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("RuntimeException"));
        assertTrue(result.content().contains("Intentional failure"));
    }

    @Test
    @DisplayName("Register multiple tools")
    void registerMultipleTools() {
        registry.register(
            ToolDefinition.builder("tool1").build(),
            tu -> ToolResult.success(tu.id(), "1")
        );
        registry.register(
            ToolDefinition.builder("tool2").build(),
            tu -> ToolResult.success(tu.id(), "2")
        );
        registry.register(
            ToolDefinition.builder("tool3").build(),
            tu -> ToolResult.success(tu.id(), "3")
        );

        assertEquals(3, registry.getDefinitions().size());
        assertTrue(registry.hasTool("tool1"));
        assertTrue(registry.hasTool("tool2"));
        assertTrue(registry.hasTool("tool3"));
    }

    @Test
    @DisplayName("Tool executor receives correct input")
    void toolExecutorReceivesCorrectInput() {
        AtomicInteger capturedA = new AtomicInteger();
        String[] capturedB = new String[1];

        ToolDefinition tool = ToolDefinition.builder("capture")
            .property("a", "integer", "")
            .property("b", "string", "")
            .build();

        registry.register(tool, tu -> {
            capturedA.set(tu.getInt("a"));
            capturedB[0] = tu.getString("b");
            return ToolResult.success(tu.id(), "captured");
        });

        ToolUse use = new ToolUse("call-1", "capture", Map.of("a", 42, "b", "hello"));
        registry.execute(use);

        assertEquals(42, capturedA.get());
        assertEquals("hello", capturedB[0]);
    }

    @Test
    @DisplayName("ToolUse helper methods work")
    void toolUseHelperMethodsWork() {
        ToolUse use = new ToolUse("id", "name", Map.of(
            "str", "hello",
            "num", 42,
            "numStr", "123",
            "bool", true,
            "boolStr", "true"
        ));

        assertEquals("hello", use.getString("str"));
        assertEquals(42, use.getInt("num"));
        assertEquals(123, use.getInt("numStr"));
        assertEquals(true, use.getBoolean("bool"));
        assertEquals(true, use.getBoolean("boolStr"));

        assertNull(use.getString("missing"));
        assertNull(use.getInt("missing"));
        assertNull(use.getBoolean("missing"));
    }

    @Test
    @DisplayName("ToolResult static factories work")
    void toolResultFactoriesWork() {
        ToolResult success = ToolResult.success("id1", "result");
        assertFalse(success.isError());
        assertEquals("id1", success.toolUseId());
        assertEquals("result", success.content());

        ToolResult successObj = ToolResult.success("id2", 123);
        assertEquals("123", successObj.content());

        ToolResult error = ToolResult.error("id3", "error message");
        assertTrue(error.isError());
        assertEquals("error message", error.content());

        ToolResult errorEx = ToolResult.error("id4", new IllegalArgumentException("bad arg"));
        assertTrue(errorEx.isError());
        assertTrue(errorEx.content().contains("IllegalArgumentException"));
        assertTrue(errorEx.content().contains("bad arg"));
    }

    @Test
    @DisplayName("Definitions are returned in registration order")
    void definitionsReturnedInOrder() {
        registry.register(ToolDefinition.builder("a").build(), tu -> ToolResult.success(tu.id(), ""));
        registry.register(ToolDefinition.builder("b").build(), tu -> ToolResult.success(tu.id(), ""));
        registry.register(ToolDefinition.builder("c").build(), tu -> ToolResult.success(tu.id(), ""));

        var defs = registry.getDefinitions();
        assertEquals("a", defs.get(0).name());
        assertEquals("b", defs.get(1).name());
        assertEquals("c", defs.get(2).name());
    }
}
