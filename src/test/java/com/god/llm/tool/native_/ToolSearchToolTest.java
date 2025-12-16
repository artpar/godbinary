package com.god.llm.tool.native_;

import com.god.llm.tool.DefaultToolRegistry;
import com.god.llm.tool.ToolDefinition;
import com.god.llm.tool.ToolRegistry;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ToolSearchToolTest {

    private ToolRegistry registry;
    private ToolSearchTool searchTool;

    @BeforeEach
    void setUp() {
        registry = new DefaultToolRegistry();

        // Register various tools for testing
        registry.register(
            ToolDefinition.builder("get_weather")
                .description("Get current weather for a location")
                .property("location", "string", "City name or coordinates")
                .required("location")
                .build(),
            use -> ToolResult.success(use.id(), "weather data")
        );

        registry.register(
            ToolDefinition.builder("get_stock_price")
                .description("Get current stock price for a symbol")
                .property("symbol", "string", "Stock ticker symbol")
                .required("symbol")
                .build(),
            use -> ToolResult.success(use.id(), "stock data")
        );

        registry.register(
            ToolDefinition.builder("send_email")
                .description("Send an email to one or more recipients")
                .property("to", "string", "Recipient email address")
                .property("subject", "string", "Email subject")
                .property("body", "string", "Email body content")
                .required("to", "subject", "body")
                .build(),
            use -> ToolResult.success(use.id(), "email sent")
        );

        registry.register(
            ToolDefinition.builder("search_database")
                .description("Search the database with SQL query")
                .property("query", "string", "SQL query to execute")
                .required("query")
                .build(),
            use -> ToolResult.success(use.id(), "query results")
        );

        registry.register(
            ToolDefinition.builder("create_file")
                .description("Create a new file with content")
                .property("path", "string", "File path")
                .property("content", "string", "File content")
                .required("path", "content")
                .build(),
            use -> ToolResult.success(use.id(), "file created")
        );

        registry.register(
            ToolDefinition.builder("read_file")
                .description("Read contents of a file")
                .property("path", "string", "File path to read")
                .required("path")
                .build(),
            use -> ToolResult.success(use.id(), "file contents")
        );

        registry.register(
            ToolDefinition.builder("delete_file")
                .description("Delete a file from the filesystem")
                .property("path", "string", "File path to delete")
                .required("path")
                .build(),
            use -> ToolResult.success(use.id(), "file deleted")
        );

        registry.register(
            ToolDefinition.builder("list_users")
                .description("List all users in the system")
                .build(),
            use -> ToolResult.success(use.id(), "users list")
        );

        registry.register(
            ToolDefinition.builder("get_user_profile")
                .description("Get profile information for a specific user")
                .property("user_id", "string", "User ID")
                .required("user_id")
                .build(),
            use -> ToolResult.success(use.id(), "user profile")
        );

        registry.register(
            ToolDefinition.builder("update_user")
                .description("Update user information")
                .property("user_id", "string", "User ID")
                .property("name", "string", "User name")
                .property("email", "string", "User email")
                .required("user_id")
                .build(),
            use -> ToolResult.success(use.id(), "user updated")
        );

        searchTool = new ToolSearchTool(registry);
    }

    // === Basic Search Tests ===

    @Test
    void searchByExactName() {
        ToolUse use = new ToolUse("test-1", "tool_search", Map.of(
            "query", "get_weather"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("get_weather"));
        assertTrue(result.content().contains("tool_reference"));
    }

    @Test
    void searchByPartialName() {
        ToolUse use = new ToolUse("test-2", "tool_search", Map.of(
            "query", "weather"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("get_weather"));
    }

    @Test
    void searchByDescription() {
        ToolUse use = new ToolUse("test-3", "tool_search", Map.of(
            "query", "email"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("send_email"));
    }

    @Test
    void searchByPropertyName() {
        ToolUse use = new ToolUse("test-4", "tool_search", Map.of(
            "query", "user_id"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        // Should find tools with user_id property
        String content = result.content();
        assertTrue(content.contains("get_user_profile") || content.contains("update_user"));
    }

    // === Regex Pattern Tests ===

    @Test
    void searchWithRegexPattern() {
        ToolUse use = new ToolUse("test-5", "tool_search", Map.of(
            "query", "get_.*"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("get_weather") ||
                   result.content().contains("get_stock_price") ||
                   result.content().contains("get_user_profile"));
    }

    @Test
    void searchWithOrPattern() {
        ToolUse use = new ToolUse("test-6", "tool_search", Map.of(
            "query", "weather|stock"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        // Should find both weather and stock tools
        String content = result.content();
        assertTrue(content.contains("weather") || content.contains("stock"));
    }

    @Test
    void searchWithWildcard() {
        ToolUse use = new ToolUse("test-7", "tool_search", Map.of(
            "query", ".*file.*"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        String content = result.content();
        assertTrue(content.contains("create_file") ||
                   content.contains("read_file") ||
                   content.contains("delete_file"));
    }

    @Test
    void searchCaseInsensitive() {
        ToolUse use = new ToolUse("test-8", "tool_search", Map.of(
            "query", "DATABASE"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("search_database"));
    }

    // === Multiple Results Tests ===

    @Test
    void searchReturnsMultipleResults() {
        ToolUse use = new ToolUse("test-9", "tool_search", Map.of(
            "query", "user"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        String content = result.content();
        // Should find multiple user-related tools
        int count = 0;
        if (content.contains("list_users")) count++;
        if (content.contains("get_user_profile")) count++;
        if (content.contains("update_user")) count++;
        assertTrue(count >= 2, "Should find at least 2 user-related tools");
    }

    @Test
    void searchLimitsToMaxResults() {
        // Search for a common pattern that matches many tools
        ToolUse use = new ToolUse("test-10", "tool_search", Map.of(
            "query", ".*"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        // Count tool_name occurrences (each result has one tool_name)
        String content = result.content();
        int count = content.split("\"tool_name\"").length - 1;
        assertTrue(count <= 5, "Should return at most 5 results, got " + count);
    }

    // === Scoring Tests ===

    @Test
    void exactNameMatchScoresHigher() {
        ToolUse use = new ToolUse("test-11", "tool_search", Map.of(
            "query", "send_email"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        // send_email should be first (highest score)
        String content = result.content();
        int sendEmailIndex = content.indexOf("send_email");
        assertTrue(sendEmailIndex > 0 && sendEmailIndex < 100,
            "Exact match should be at the start of results");
    }

    // === No Results Tests ===

    @Test
    void searchNoResults() {
        ToolUse use = new ToolUse("test-12", "tool_search", Map.of(
            "query", "nonexistent_tool_xyz"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("\"tool_references\":[]"));
        assertTrue(result.content().contains("No tools found"));
    }

    // === Error Cases ===

    @Test
    void missingQuery() {
        ToolUse use = new ToolUse("test-13", "tool_search", Map.of());
        ToolResult result = searchTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("query is required"));
    }

    @Test
    void emptyQuery() {
        ToolUse use = new ToolUse("test-14", "tool_search", Map.of(
            "query", ""
        ));
        ToolResult result = searchTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("query is required"));
    }

    @Test
    void invalidRegexPattern() {
        ToolUse use = new ToolUse("test-15", "tool_search", Map.of(
            "query", "[invalid"
        ));
        ToolResult result = searchTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("Invalid regex"));
    }

    @Test
    void queryTooLong() {
        String longQuery = "a".repeat(250);
        ToolUse use = new ToolUse("test-16", "tool_search", Map.of(
            "query", longQuery
        ));
        ToolResult result = searchTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("too long"));
    }

    // === Result Format Tests ===

    @Test
    void resultContainsToolName() {
        ToolUse use = new ToolUse("test-17", "tool_search", Map.of(
            "query", "weather"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("\"tool_name\":\"get_weather\""));
    }

    @Test
    void resultContainsDescription() {
        ToolUse use = new ToolUse("test-18", "tool_search", Map.of(
            "query", "weather"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("\"description\":"));
        // Description should be present (possibly truncated)
        assertTrue(result.content().contains("weather") || result.content().contains("location"));
    }

    @Test
    void resultContainsScore() {
        ToolUse use = new ToolUse("test-19", "tool_search", Map.of(
            "query", "weather"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("\"score\":"));
    }

    @Test
    void resultContainsCount() {
        ToolUse use = new ToolUse("test-20", "tool_search", Map.of(
            "query", "file"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("\"count\":"));
    }

    // === Special Cases ===

    @Test
    void searchExcludesToolSearchItself() {
        // Register the search tool itself
        searchTool.registerWith(registry);

        ToolUse use = new ToolUse("test-21", "tool_search", Map.of(
            "query", "search"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        // Should find search_database but NOT tool_search itself
        assertTrue(result.content().contains("search_database"));
        // Check that tool_search is not in the results (it should be excluded)
        String content = result.content();
        int toolSearchCount = content.split("\"tool_name\":\"tool_search\"").length - 1;
        assertEquals(0, toolSearchCount, "tool_search should be excluded from results");
    }

    @Test
    void searchWithComplexRegex() {
        ToolUse use = new ToolUse("test-22", "tool_search", Map.of(
            "query", "^(get|list)_.*$"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        String content = result.content();
        // Should match get_* and list_* tools
        assertTrue(content.contains("get_") || content.contains("list_"));
    }

    @Test
    void searchWithCaseSensitiveFlag() {
        ToolUse use = new ToolUse("test-23", "tool_search", Map.of(
            "query", "(?-i)DATABASE"
        ));
        ToolResult result = searchTool.execute(use);

        assertFalse(result.isError());
        // Case-sensitive search for uppercase "DATABASE" - should not find anything
        // since our tool descriptions use lowercase
        String content = result.content();
        assertFalse(content.contains("search_database"));
    }
}
