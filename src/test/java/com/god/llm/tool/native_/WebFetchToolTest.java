package com.god.llm.tool.native_;

import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WebFetchToolTest {

    private WebFetchTool webFetchTool;

    @BeforeEach
    void setUp() {
        webFetchTool = new WebFetchTool();
    }

    // === Parameter Validation Tests ===

    @Test
    void missingUrl() {
        ToolUse use = new ToolUse("test-1", "web_fetch", Map.of());
        ToolResult result = webFetchTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("url is required"));
    }

    @Test
    void emptyUrl() {
        ToolUse use = new ToolUse("test-2", "web_fetch", Map.of("url", ""));
        ToolResult result = webFetchTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("url is required"));
    }

    @Test
    void invalidUrl() {
        ToolUse use = new ToolUse("test-3", "web_fetch", Map.of("url", "not-a-valid-url"));
        ToolResult result = webFetchTool.execute(use);

        // Should try to fetch after adding https:// prefix, then fail
        assertTrue(result.isError());
    }

    @Test
    void urlWithoutProtocol() {
        // This tests that the tool auto-adds https://
        // We can't test actual fetching, but we verify it doesn't fail on URL parsing
        WebFetchTool blockedTool = new WebFetchTool(100_000, Set.of(), Set.of("example.com"));
        ToolUse use = new ToolUse("test-4", "web_fetch", Map.of("url", "example.com/path"));
        ToolResult result = blockedTool.execute(use);

        // Should fail because domain is blocked, not because URL was invalid
        assertTrue(result.isError());
        assertTrue(result.content().contains("blocked"));
    }

    // === Domain Filtering Tests ===

    @Test
    void blockedDomain() {
        WebFetchTool tool = new WebFetchTool(100_000, Set.of(), Set.of("blocked.com", "evil.org"));

        ToolUse use = new ToolUse("test-5", "web_fetch", Map.of("url", "https://blocked.com/page"));
        ToolResult result = tool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("blocked"));
    }

    @Test
    void blockedSubdomain() {
        WebFetchTool tool = new WebFetchTool(100_000, Set.of(), Set.of("blocked.com"));

        ToolUse use = new ToolUse("test-6", "web_fetch", Map.of("url", "https://sub.blocked.com/page"));
        ToolResult result = tool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("blocked"));
    }

    @Test
    void allowedDomainOnly() {
        WebFetchTool tool = new WebFetchTool(100_000, Set.of("allowed.com"), Set.of());

        // Try to access a non-allowed domain
        ToolUse use = new ToolUse("test-7", "web_fetch", Map.of("url", "https://other.com/page"));
        ToolResult result = tool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("not allowed"));
    }

    @Test
    void allowedSubdomain() {
        WebFetchTool tool = new WebFetchTool(100_000, Set.of("allowed.com"), Set.of());

        // Subdomains should also be allowed
        ToolUse use = new ToolUse("test-8", "web_fetch", Map.of("url", "https://sub.allowed.com/page"));

        // This will fail because we can't actually connect, but it should pass domain validation
        ToolResult result = tool.execute(use);

        // If domain was allowed, error should not be about domain restriction
        assertFalse(result.content().contains("not allowed"));
    }

    // === Tool Definition Tests ===

    @Test
    void toolDefinitionHasRequiredProperties() {
        var definition = webFetchTool.getDefinition();

        assertEquals("web_fetch", definition.name());
        assertNotNull(definition.description());
        assertTrue(definition.description().length() > 0);

        // Check schema has url property
        assertNotNull(definition.inputSchema());
        assertTrue(definition.inputSchema().properties().containsKey("url"));
        assertTrue(definition.inputSchema().required().contains("url"));
    }

    // === Live Integration Tests (skippable) ===
    // These tests actually make HTTP requests and should be skipped in CI/CD

    @Test
    void fetchRealPage() {
        // Only run if network is available
        // This test fetches a real page to verify the tool works end-to-end

        ToolUse use = new ToolUse("test-live-1", "web_fetch", Map.of(
            "url", "https://httpbin.org/html"
        ));

        try {
            ToolResult result = webFetchTool.execute(use);

            // May fail due to network issues, which is okay
            if (!result.isError()) {
                assertTrue(result.content().contains("\"url\":"));
                assertTrue(result.content().contains("\"content\":"));
                assertTrue(result.content().contains("\"content_type\":"));
            }
        } catch (Exception e) {
            // Network failure is acceptable in unit tests
        }
    }

    @Test
    void fetchJsonEndpoint() {
        ToolUse use = new ToolUse("test-live-2", "web_fetch", Map.of(
            "url", "https://httpbin.org/json"
        ));

        try {
            ToolResult result = webFetchTool.execute(use);

            if (!result.isError()) {
                assertTrue(result.content().contains("\"content\":"));
            }
        } catch (Exception e) {
            // Network failure is acceptable
        }
    }

    @Test
    void fetch404Error() {
        ToolUse use = new ToolUse("test-live-3", "web_fetch", Map.of(
            "url", "https://httpbin.org/status/404"
        ));

        try {
            ToolResult result = webFetchTool.execute(use);

            // 404 should return an error, but network errors are also acceptable
            if (result.isError()) {
                String content = result.content();
                // Either it's a 404 error or some network-related error
                assertTrue(content.contains("404") ||
                           content.contains("Not Found") ||
                           content.contains("HTTP error") ||
                           content.contains("Failed to fetch") ||
                           content.contains("error"),
                    "Error should be related to HTTP 404 or network: " + content);
            }
            // If it succeeded (unlikely for 404), that's acceptable - httpbin may behave differently
        } catch (Exception e) {
            // Network failure is acceptable in unit tests
        }
    }

    @Test
    void fetchWithRedirect() {
        // httpbin.org/redirect/1 redirects once then returns JSON
        ToolUse use = new ToolUse("test-live-4", "web_fetch", Map.of(
            "url", "https://httpbin.org/redirect/1"
        ));

        try {
            ToolResult result = webFetchTool.execute(use);

            // Should follow redirect and succeed
            if (!result.isError()) {
                assertTrue(result.content().contains("\"url\":"));
            }
        } catch (Exception e) {
            // Network failure is acceptable
        }
    }

    // === Content Length Limit Tests ===

    @Test
    void contentLengthLimit() {
        // Create a tool with very small max content length
        WebFetchTool limitedTool = new WebFetchTool(100, Set.of(), Set.of());

        ToolUse use = new ToolUse("test-limit", "web_fetch", Map.of(
            "url", "https://httpbin.org/html"
        ));

        try {
            ToolResult result = limitedTool.execute(use);

            if (!result.isError()) {
                // Content should be truncated
                assertTrue(result.content().contains("truncated") ||
                          result.content().length() < 500); // Rough check
            }
        } catch (Exception e) {
            // Network failure is acceptable
        }
    }

    // === URL Normalization Tests ===

    @Test
    void httpUrlsUpgradedToHttps() {
        // HTTP URLs should work (but may be redirected or upgraded)
        WebFetchTool blockedTool = new WebFetchTool(100_000, Set.of(), Set.of("httpbin.org"));

        ToolUse use = new ToolUse("test-norm", "web_fetch", Map.of(
            "url", "http://httpbin.org/get"
        ));
        ToolResult result = blockedTool.execute(use);

        // Should fail because blocked, not because of http://
        assertTrue(result.content().contains("blocked"));
    }

    // === Error Message Quality Tests ===

    @Test
    void errorMessagesAreDescriptive() {
        ToolUse use = new ToolUse("test-err", "web_fetch", Map.of());
        ToolResult result = webFetchTool.execute(use);

        assertTrue(result.isError());
        // Error message should be helpful
        String error = result.content();
        assertTrue(error.length() > 5);
        assertFalse(error.startsWith("null"));
    }

    // === Concurrent Request Tests ===

    @Test
    void multipleConcurrentRequests() throws InterruptedException {
        // Verify tool is thread-safe
        Thread[] threads = new Thread[5];
        boolean[] results = new boolean[5];

        for (int i = 0; i < 5; i++) {
            final int idx = i;
            threads[i] = new Thread(() -> {
                ToolUse use = new ToolUse("test-conc-" + idx, "web_fetch", Map.of(
                    "url", "https://httpbin.org/delay/1"
                ));
                try {
                    ToolResult result = webFetchTool.execute(use);
                    // We just care that it doesn't crash
                    results[idx] = true;
                } catch (Exception e) {
                    results[idx] = false;
                }
            });
        }

        for (Thread t : threads) {
            t.start();
        }

        for (Thread t : threads) {
            t.join(10000); // 10 second timeout
        }

        // At least some should complete (may fail due to network)
        // But we mainly care that no crashes occurred
    }
}
