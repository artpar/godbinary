package com.god.llm.tool.native_;

import com.god.llm.tool.ToolDefinition;
import com.god.llm.tool.ToolRegistry;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Text editor tool for viewing and modifying files.
 * Implements Claude's str_replace_based_edit_tool pattern.
 */
public class TextEditorTool {
    private static final Logger log = LoggerFactory.getLogger(TextEditorTool.class);

    private final Path workingDirectory;

    public TextEditorTool() {
        this(Path.of(System.getProperty("user.dir")));
    }

    public TextEditorTool(Path workingDirectory) {
        this.workingDirectory = workingDirectory;
    }

    /**
     * Get the tool definition.
     */
    public ToolDefinition getDefinition() {
        return ToolDefinition.builder("str_replace_based_edit_tool")
            .description("View, create, and edit text files. " +
                "Commands: view (read file with line numbers), " +
                "str_replace (replace exact text match), " +
                "create (create new file), " +
                "insert (insert text after a line).")
            .enumProperty("command", "The command to execute", "view", "str_replace", "create", "insert")
            .property("path", "string", "File path (absolute or relative)")
            .property("view_range", "array", "Optional [start_line, end_line] for view command (1-indexed)")
            .property("old_str", "string", "Text to replace (for str_replace)")
            .property("new_str", "string", "Replacement text (for str_replace/insert)")
            .property("file_text", "string", "Content for new file (for create)")
            .property("insert_line", "integer", "Line number to insert after (for insert, 0 for start)")
            .required("command", "path")
            .build();
    }

    /**
     * Register this tool with a registry.
     */
    public void registerWith(ToolRegistry registry) {
        registry.register(getDefinition(), this::execute);
    }

    /**
     * Execute a text editor command.
     */
    public ToolResult execute(ToolUse use) {
        String command = use.getString("command");
        String pathStr = use.getString("path");

        if (command == null || command.isBlank()) {
            return ToolResult.error(use.id(), "command is required");
        }
        if (pathStr == null || pathStr.isBlank()) {
            return ToolResult.error(use.id(), "path is required");
        }

        Path path = resolvePath(pathStr);

        return switch (command) {
            case "view" -> executeView(use, path);
            case "str_replace" -> executeStrReplace(use, path);
            case "create" -> executeCreate(use, path);
            case "insert" -> executeInsert(use, path);
            default -> ToolResult.error(use.id(), "Unknown command: " + command);
        };
    }

    private ToolResult executeView(ToolUse use, Path path) {
        if (!Files.exists(path)) {
            return ToolResult.error(use.id(), "File not found: " + path);
        }
        if (!Files.isRegularFile(path)) {
            // If it's a directory, list contents
            if (Files.isDirectory(path)) {
                try {
                    StringBuilder sb = new StringBuilder();
                    sb.append("Directory: ").append(path).append("\n");
                    Files.list(path).forEach(p -> {
                        String name = p.getFileName().toString();
                        if (Files.isDirectory(p)) {
                            name += "/";
                        }
                        sb.append("- ").append(name).append("\n");
                    });
                    return ToolResult.success(use.id(), sb.toString());
                } catch (IOException e) {
                    return ToolResult.error(use.id(), "Failed to list directory: " + e.getMessage());
                }
            }
            return ToolResult.error(use.id(), "Not a regular file: " + path);
        }

        try {
            List<String> lines = Files.readAllLines(path);

            // Handle view_range
            int startLine = 1;
            int endLine = lines.size();

            Object viewRangeObj = use.input().get("view_range");
            if (viewRangeObj instanceof List<?> viewRange && viewRange.size() >= 2) {
                startLine = toInt(viewRange.get(0), 1);
                endLine = toInt(viewRange.get(1), lines.size());
            }

            // Clamp to valid range
            startLine = Math.max(1, Math.min(startLine, lines.size()));
            endLine = Math.max(startLine, Math.min(endLine, lines.size()));

            // Build output with line numbers
            StringBuilder sb = new StringBuilder();
            for (int i = startLine - 1; i < endLine; i++) {
                sb.append(String.format("%6d\t%s\n", i + 1, lines.get(i)));
            }

            log.info("Viewed {} lines {}-{} of {}", endLine - startLine + 1, startLine, endLine, path);
            return ToolResult.success(use.id(), sb.toString());

        } catch (IOException e) {
            return ToolResult.error(use.id(), "Failed to read file: " + e.getMessage());
        }
    }

    private ToolResult executeStrReplace(ToolUse use, Path path) {
        String oldStr = use.getString("old_str");
        String newStr = use.getString("new_str");

        if (oldStr == null) {
            return ToolResult.error(use.id(), "old_str is required for str_replace");
        }
        if (newStr == null) {
            newStr = ""; // Allow deletion
        }

        if (!Files.exists(path)) {
            return ToolResult.error(use.id(), "File not found: " + path);
        }

        try {
            String content = Files.readString(path);

            // Check for uniqueness
            int count = countOccurrences(content, oldStr);
            if (count == 0) {
                return ToolResult.error(use.id(),
                    "old_str not found in file. Make sure the string matches exactly (including whitespace).");
            }
            if (count > 1) {
                return ToolResult.error(use.id(),
                    "old_str appears " + count + " times in file. It must be unique for replacement. " +
                    "Provide more surrounding context to make it unique.");
            }

            // Perform replacement
            String newContent = content.replace(oldStr, newStr);
            Files.writeString(path, newContent);

            log.info("Replaced text in {}", path);
            return ToolResult.success(use.id(),
                "{\"success\":true,\"message\":\"Text replaced successfully\"}");

        } catch (IOException e) {
            return ToolResult.error(use.id(), "Failed to edit file: " + e.getMessage());
        }
    }

    private ToolResult executeCreate(ToolUse use, Path path) {
        String fileText = use.getString("file_text");

        if (fileText == null) {
            fileText = "";
        }

        if (Files.exists(path)) {
            return ToolResult.error(use.id(),
                "File already exists: " + path + ". Use str_replace to modify existing files.");
        }

        try {
            // Create parent directories if needed
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }

            Files.writeString(path, fileText);
            log.info("Created file: {} ({} bytes)", path, fileText.length());
            return ToolResult.success(use.id(),
                "{\"success\":true,\"path\":\"" + escapeJson(path.toString()) +
                "\",\"bytes_written\":" + fileText.length() + "}");

        } catch (IOException e) {
            return ToolResult.error(use.id(), "Failed to create file: " + e.getMessage());
        }
    }

    private ToolResult executeInsert(ToolUse use, Path path) {
        Integer insertLine = use.getInt("insert_line");
        String newStr = use.getString("new_str");

        if (insertLine == null) {
            return ToolResult.error(use.id(), "insert_line is required for insert");
        }
        if (newStr == null) {
            return ToolResult.error(use.id(), "new_str is required for insert");
        }

        if (!Files.exists(path)) {
            return ToolResult.error(use.id(), "File not found: " + path);
        }

        try {
            List<String> lines = new ArrayList<>(Files.readAllLines(path));

            // Clamp insert_line to valid range (0 = insert at start)
            int lineNum = Math.max(0, Math.min(insertLine, lines.size()));

            // Split new_str into lines
            String[] newLines = newStr.split("\n", -1);

            // Insert at position
            for (int i = newLines.length - 1; i >= 0; i--) {
                lines.add(lineNum, newLines[i]);
            }

            Files.write(path, lines);
            log.info("Inserted {} lines after line {} in {}", newLines.length, insertLine, path);
            return ToolResult.success(use.id(),
                "{\"success\":true,\"lines_inserted\":" + newLines.length + "}");

        } catch (IOException e) {
            return ToolResult.error(use.id(), "Failed to insert into file: " + e.getMessage());
        }
    }

    private Path resolvePath(String pathStr) {
        Path path = Path.of(pathStr);
        if (path.isAbsolute()) {
            return path;
        }
        return workingDirectory.resolve(path);
    }

    private int countOccurrences(String str, String sub) {
        int count = 0;
        int idx = 0;
        while ((idx = str.indexOf(sub, idx)) != -1) {
            count++;
            idx += sub.length();
        }
        return count;
    }

    private int toInt(Object obj, int defaultValue) {
        if (obj instanceof Number n) {
            return n.intValue();
        }
        if (obj instanceof String s) {
            try {
                return Integer.parseInt(s);
            } catch (NumberFormatException e) {
                return defaultValue;
            }
        }
        return defaultValue;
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
