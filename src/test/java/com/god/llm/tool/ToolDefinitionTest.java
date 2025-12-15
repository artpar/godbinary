package com.god.llm.tool;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ToolDefinition Tests")
class ToolDefinitionTest {

    @Test
    @DisplayName("Builder creates tool with name and description")
    void builderCreatesBasicTool() {
        ToolDefinition tool = ToolDefinition.builder("search")
            .description("Search the web")
            .build();

        assertEquals("search", tool.name());
        assertEquals("Search the web", tool.description());
        assertNotNull(tool.inputSchema());
        assertEquals("object", tool.inputSchema().type());
    }

    @Test
    @DisplayName("Builder adds properties")
    void builderAddsProperties() {
        ToolDefinition tool = ToolDefinition.builder("calculate")
            .description("Perform calculation")
            .property("x", "number", "First operand")
            .property("y", "number", "Second operand")
            .property("operation", "string", "The operation")
            .build();

        var props = tool.inputSchema().properties();
        assertEquals(3, props.size());

        assertEquals("number", props.get("x").type());
        assertEquals("First operand", props.get("x").description());

        assertEquals("string", props.get("operation").type());
    }

    @Test
    @DisplayName("Builder adds enum property")
    void builderAddsEnumProperty() {
        ToolDefinition tool = ToolDefinition.builder("format")
            .description("Format text")
            .enumProperty("style", "The formatting style", "bold", "italic", "underline")
            .build();

        var styleProp = tool.inputSchema().properties().get("style");
        assertEquals("string", styleProp.type());
        assertEquals(List.of("bold", "italic", "underline"), styleProp.enumValues());
    }

    @Test
    @DisplayName("Builder adds required properties")
    void builderAddsRequiredProperties() {
        ToolDefinition tool = ToolDefinition.builder("send_email")
            .description("Send an email")
            .property("to", "string", "Recipient")
            .property("subject", "string", "Subject line")
            .property("body", "string", "Email body")
            .required("to", "subject")
            .build();

        List<String> required = tool.inputSchema().required();
        assertEquals(2, required.size());
        assertTrue(required.contains("to"));
        assertTrue(required.contains("subject"));
        assertFalse(required.contains("body"));
    }

    @Test
    @DisplayName("Builder creates minimal tool")
    void builderCreatesMinimalTool() {
        ToolDefinition tool = ToolDefinition.builder("noop")
            .build();

        assertEquals("noop", tool.name());
        assertEquals("", tool.description());
        assertTrue(tool.inputSchema().properties().isEmpty());
        assertTrue(tool.inputSchema().required().isEmpty());
    }

    @Test
    @DisplayName("JsonSchema builder works correctly")
    void jsonSchemaBuilderWorks() {
        JsonSchema schema = JsonSchema.builder()
            .type("object")
            .property("name", "string", "The name")
            .property("count", "integer", "The count")
            .required("name")
            .build();

        assertEquals("object", schema.type());
        assertEquals(2, schema.properties().size());
        assertEquals(1, schema.required().size());
        assertEquals("name", schema.required().get(0));
    }

    @Test
    @DisplayName("PropertySchema stores all fields")
    void propertySchemaStoresAllFields() {
        JsonSchema.PropertySchema prop = new JsonSchema.PropertySchema(
            "string",
            "A description",
            List.of("a", "b", "c")
        );

        assertEquals("string", prop.type());
        assertEquals("A description", prop.description());
        assertEquals(List.of("a", "b", "c"), prop.enumValues());
    }

    @Test
    @DisplayName("PropertySchema enum can be null")
    void propertySchemaEnumCanBeNull() {
        JsonSchema.PropertySchema prop = new JsonSchema.PropertySchema(
            "number",
            "A number",
            null
        );

        assertNull(prop.enumValues());
    }
}
