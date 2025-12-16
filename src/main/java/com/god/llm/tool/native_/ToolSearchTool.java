package com.god.llm.tool.native_;

import com.god.llm.tool.ToolDefinition;
import com.god.llm.tool.ToolRegistry;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Tool search tool for discovering tools by regex pattern.
 * Searches tool names and descriptions to find matching tools.
 */
public class ToolSearchTool {
    private static final Logger log = LoggerFactory.getLogger(ToolSearchTool.class);

    private static final int MAX_RESULTS = 5;
    private static final int MAX_QUERY_LENGTH = 200;

    private final ToolRegistry registry;

    public ToolSearchTool(ToolRegistry registry) {
        this.registry = registry;
    }

    /**
     * Get the tool definition.
     */
    public ToolDefinition getDefinition() {
        return ToolDefinition.builder("tool_search")
            .description("Search for tools by name or description using regex patterns. " +
                "Returns up to " + MAX_RESULTS + " matching tools. " +
                "Use this when you have many tools and need to find the right one. " +
                "Examples: 'weather' finds tools with weather in name/description, " +
                "'get_.*_data' finds tools matching that pattern.")
            .property("query", "string", "Regex pattern to search for (max " + MAX_QUERY_LENGTH + " chars)")
            .required("query")
            .build();
    }

    /**
     * Register this tool with a registry.
     */
    public void registerWith(ToolRegistry registry) {
        registry.register(getDefinition(), this::execute);
    }

    /**
     * Search for tools matching the pattern.
     */
    public ToolResult execute(ToolUse use) {
        String query = use.getString("query");

        if (query == null || query.isBlank()) {
            return ToolResult.error(use.id(), "query is required");
        }

        if (query.length() > MAX_QUERY_LENGTH) {
            return ToolResult.error(use.id(),
                "Query too long: " + query.length() + " chars (max " + MAX_QUERY_LENGTH + ")");
        }

        log.info("Searching tools with pattern: {}", query);

        Pattern pattern;
        try {
            // Case-insensitive by default unless query starts with (?-i) or similar
            if (!query.contains("(?") || query.startsWith("(?i)")) {
                pattern = Pattern.compile(query, Pattern.CASE_INSENSITIVE);
            } else {
                pattern = Pattern.compile(query);
            }
        } catch (PatternSyntaxException e) {
            return ToolResult.error(use.id(),
                "Invalid regex pattern: " + e.getMessage());
        }

        List<ToolDefinition> definitions = registry.getDefinitions();
        List<MatchedTool> matches = new ArrayList<>();

        for (ToolDefinition tool : definitions) {
            // Skip the search tool itself
            if (tool.name().equals("tool_search")) {
                continue;
            }

            int score = calculateMatchScore(tool, pattern);
            if (score > 0) {
                matches.add(new MatchedTool(tool, score));
            }
        }

        // Sort by score (descending) and take top N
        matches.sort((a, b) -> Integer.compare(b.score, a.score));
        List<MatchedTool> topMatches = matches.stream().limit(MAX_RESULTS).toList();

        if (topMatches.isEmpty()) {
            log.info("No tools found matching pattern: {}", query);
            return ToolResult.success(use.id(), buildNoResultsResponse());
        }

        log.info("Found {} tools matching pattern: {}", topMatches.size(), query);
        return ToolResult.success(use.id(), buildResultResponse(topMatches));
    }

    private int calculateMatchScore(ToolDefinition tool, Pattern pattern) {
        int score = 0;

        // Check name (higher weight)
        Matcher nameMatcher = pattern.matcher(tool.name());
        if (nameMatcher.find()) {
            score += 10;
            // Exact match gets bonus
            if (nameMatcher.group().equals(tool.name())) {
                score += 5;
            }
        }

        // Check description
        Matcher descMatcher = pattern.matcher(tool.description());
        if (descMatcher.find()) {
            score += 5;
        }

        // Check property names in schema
        if (tool.inputSchema() != null && tool.inputSchema().properties() != null) {
            for (String propName : tool.inputSchema().properties().keySet()) {
                if (pattern.matcher(propName).find()) {
                    score += 2;
                }
            }
        }

        return score;
    }

    private String buildNoResultsResponse() {
        return "{\"tool_references\":[],\"message\":\"No tools found matching the query\"}";
    }

    private String buildResultResponse(List<MatchedTool> matches) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"tool_references\":[");

        boolean first = true;
        for (MatchedTool match : matches) {
            if (!first) sb.append(",");
            first = false;

            sb.append("{\"type\":\"tool_reference\",\"tool_name\":\"")
              .append(escapeJson(match.tool.name()))
              .append("\",\"description\":\"")
              .append(escapeJson(truncate(match.tool.description(), 100)))
              .append("\",\"score\":")
              .append(match.score)
              .append("}");
        }

        sb.append("],\"count\":").append(matches.size()).append("}");
        return sb.toString();
    }

    private static class MatchedTool {
        final ToolDefinition tool;
        final int score;

        MatchedTool(ToolDefinition tool, int score) {
            this.tool = tool;
            this.score = score;
        }
    }

    private String truncate(String s, int maxLen) {
        if (s == null || s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "...";
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t");
    }
}
