package com.god.llm.tool.native_;

import com.god.llm.tool.ToolDefinition;
import com.god.llm.tool.ToolRegistry;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import com.god.session.SessionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Memory tool for persistent key-value storage in database.
 * Implements Claude's memory tool pattern with database-backed persistence.
 */
public class MemoryTool {
    private static final Logger log = LoggerFactory.getLogger(MemoryTool.class);

    private static final String MEMORIES_PREFIX = "/memories";

    private final SessionStore sessionStore;

    public MemoryTool(SessionStore sessionStore) {
        this.sessionStore = sessionStore;
    }

    /**
     * Get the tool definition.
     */
    public ToolDefinition getDefinition() {
        return ToolDefinition.builder("memory")
            .description("Store and retrieve persistent memories. " +
                "Memories are stored in the session database and persist across conversations. " +
                "Commands: view (list directory or read file), " +
                "create (create new memory), " +
                "str_replace (update memory content), " +
                "insert (insert text at line), " +
                "delete (remove memory), " +
                "rename (rename memory path).")
            .enumProperty("command", "The command to execute",
                "view", "create", "str_replace", "insert", "delete", "rename")
            .property("path", "string", "Memory path (e.g., /memories/notes.txt)")
            .property("file_text", "string", "Content for new memory (for create)")
            .property("old_str", "string", "Text to replace (for str_replace)")
            .property("new_str", "string", "Replacement/insertion text (for str_replace/insert)")
            .property("insert_line", "integer", "Line number to insert after (for insert, 0 for start)")
            .property("old_path", "string", "Current path (for rename)")
            .property("new_path", "string", "New path (for rename)")
            .property("view_range", "array", "Optional [start_line, end_line] for view (1-indexed)")
            .required("command")
            .build();
    }

    /**
     * Register this tool with a registry.
     */
    public void registerWith(ToolRegistry registry) {
        registry.register(getDefinition(), this::execute);
    }

    /**
     * Execute a memory command.
     */
    public ToolResult execute(ToolUse use) {
        String command = use.getString("command");

        if (command == null || command.isBlank()) {
            return ToolResult.error(use.id(), "command is required");
        }

        return switch (command) {
            case "view" -> executeView(use);
            case "create" -> executeCreate(use);
            case "str_replace" -> executeStrReplace(use);
            case "insert" -> executeInsert(use);
            case "delete" -> executeDelete(use);
            case "rename" -> executeRename(use);
            default -> ToolResult.error(use.id(), "Unknown command: " + command);
        };
    }

    private ToolResult executeView(ToolUse use) {
        String path = use.getString("path");

        // If no path or root memories path, list all memories
        if (path == null || path.isBlank() || path.equals(MEMORIES_PREFIX) || path.equals(MEMORIES_PREFIX + "/")) {
            List<String> memories = sessionStore.listMemories();
            StringBuilder sb = new StringBuilder();
            sb.append("Directory: ").append(MEMORIES_PREFIX).append("\n");
            for (String m : memories) {
                sb.append("- ").append(m.substring(MEMORIES_PREFIX.length() + 1)).append("\n");
            }
            if (memories.isEmpty()) {
                sb.append("(empty)\n");
            }
            return ToolResult.success(use.id(), sb.toString());
        }

        // Validate path
        if (!validatePath(path)) {
            return ToolResult.error(use.id(),
                "Invalid path: must start with " + MEMORIES_PREFIX);
        }

        String content = sessionStore.loadMemory(path);
        if (content == null) {
            return ToolResult.error(use.id(), "Memory not found: " + path);
        }

        // Handle view_range
        String[] lines = content.split("\n", -1);
        int startLine = 1;
        int endLine = lines.length;

        Object viewRangeObj = use.input().get("view_range");
        if (viewRangeObj instanceof List<?> viewRange && viewRange.size() >= 2) {
            startLine = toInt(viewRange.get(0), 1);
            endLine = toInt(viewRange.get(1), lines.length);
        }

        // Clamp to valid range
        startLine = Math.max(1, Math.min(startLine, lines.length));
        endLine = Math.max(startLine, Math.min(endLine, lines.length));

        // Build output with line numbers
        StringBuilder sb = new StringBuilder();
        for (int i = startLine - 1; i < endLine; i++) {
            sb.append(String.format("%6d\t%s\n", i + 1, lines[i]));
        }

        log.info("Viewed memory: {} (lines {}-{})", path, startLine, endLine);
        return ToolResult.success(use.id(), sb.toString());
    }

    private ToolResult executeCreate(ToolUse use) {
        String path = use.getString("path");
        String fileText = use.getString("file_text");

        if (path == null || path.isBlank()) {
            return ToolResult.error(use.id(), "path is required for create");
        }
        if (!validatePath(path)) {
            return ToolResult.error(use.id(),
                "Invalid path: must start with " + MEMORIES_PREFIX);
        }
        if (fileText == null) {
            fileText = "";
        }

        // Check if already exists
        if (sessionStore.loadMemory(path) != null) {
            return ToolResult.error(use.id(),
                "Memory already exists: " + path + ". Use str_replace to modify.");
        }

        sessionStore.saveMemory(path, fileText);
        log.info("Created memory: {} ({} bytes)", path, fileText.length());
        return ToolResult.success(use.id(),
            "{\"success\":true,\"path\":\"" + escapeJson(path) +
            "\",\"bytes_written\":" + fileText.length() + "}");
    }

    private ToolResult executeStrReplace(ToolUse use) {
        String path = use.getString("path");
        String oldStr = use.getString("old_str");
        String newStr = use.getString("new_str");

        if (path == null || path.isBlank()) {
            return ToolResult.error(use.id(), "path is required for str_replace");
        }
        if (!validatePath(path)) {
            return ToolResult.error(use.id(),
                "Invalid path: must start with " + MEMORIES_PREFIX);
        }
        if (oldStr == null) {
            return ToolResult.error(use.id(), "old_str is required for str_replace");
        }
        if (newStr == null) {
            newStr = "";
        }

        String content = sessionStore.loadMemory(path);
        if (content == null) {
            return ToolResult.error(use.id(), "Memory not found: " + path);
        }

        // Check for uniqueness
        int count = countOccurrences(content, oldStr);
        if (count == 0) {
            return ToolResult.error(use.id(),
                "old_str not found in memory. Make sure the string matches exactly.");
        }
        if (count > 1) {
            return ToolResult.error(use.id(),
                "old_str appears " + count + " times. It must be unique for replacement.");
        }

        String newContent = content.replace(oldStr, newStr);
        sessionStore.saveMemory(path, newContent);

        log.info("Updated memory: {}", path);
        return ToolResult.success(use.id(),
            "{\"success\":true,\"message\":\"Memory updated successfully\"}");
    }

    private ToolResult executeInsert(ToolUse use) {
        String path = use.getString("path");
        Integer insertLine = use.getInt("insert_line");
        String newStr = use.getString("new_str");

        if (path == null || path.isBlank()) {
            return ToolResult.error(use.id(), "path is required for insert");
        }
        if (!validatePath(path)) {
            return ToolResult.error(use.id(),
                "Invalid path: must start with " + MEMORIES_PREFIX);
        }
        if (insertLine == null) {
            return ToolResult.error(use.id(), "insert_line is required for insert");
        }
        if (newStr == null) {
            return ToolResult.error(use.id(), "new_str is required for insert");
        }

        String content = sessionStore.loadMemory(path);
        if (content == null) {
            return ToolResult.error(use.id(), "Memory not found: " + path);
        }

        List<String> lines = new ArrayList<>(Arrays.asList(content.split("\n", -1)));
        int lineNum = Math.max(0, Math.min(insertLine, lines.size()));

        String[] newLines = newStr.split("\n", -1);
        for (int i = newLines.length - 1; i >= 0; i--) {
            lines.add(lineNum, newLines[i]);
        }

        String newContent = String.join("\n", lines);
        sessionStore.saveMemory(path, newContent);

        log.info("Inserted {} lines after line {} in memory {}", newLines.length, insertLine, path);
        return ToolResult.success(use.id(),
            "{\"success\":true,\"lines_inserted\":" + newLines.length + "}");
    }

    private ToolResult executeDelete(ToolUse use) {
        String path = use.getString("path");

        if (path == null || path.isBlank()) {
            return ToolResult.error(use.id(), "path is required for delete");
        }
        if (!validatePath(path)) {
            return ToolResult.error(use.id(),
                "Invalid path: must start with " + MEMORIES_PREFIX);
        }

        if (sessionStore.loadMemory(path) == null) {
            return ToolResult.error(use.id(), "Memory not found: " + path);
        }

        sessionStore.deleteMemory(path);
        log.info("Deleted memory: {}", path);
        return ToolResult.success(use.id(),
            "{\"success\":true,\"message\":\"Memory deleted\"}");
    }

    private ToolResult executeRename(ToolUse use) {
        String oldPath = use.getString("old_path");
        String newPath = use.getString("new_path");

        if (oldPath == null || oldPath.isBlank()) {
            return ToolResult.error(use.id(), "old_path is required for rename");
        }
        if (newPath == null || newPath.isBlank()) {
            return ToolResult.error(use.id(), "new_path is required for rename");
        }
        if (!validatePath(oldPath) || !validatePath(newPath)) {
            return ToolResult.error(use.id(),
                "Invalid path: both paths must start with " + MEMORIES_PREFIX);
        }

        if (sessionStore.loadMemory(oldPath) == null) {
            return ToolResult.error(use.id(), "Memory not found: " + oldPath);
        }
        if (sessionStore.loadMemory(newPath) != null) {
            return ToolResult.error(use.id(), "Destination already exists: " + newPath);
        }

        sessionStore.renameMemory(oldPath, newPath);
        log.info("Renamed memory: {} -> {}", oldPath, newPath);
        return ToolResult.success(use.id(),
            "{\"success\":true,\"old_path\":\"" + escapeJson(oldPath) +
            "\",\"new_path\":\"" + escapeJson(newPath) + "\"}");
    }

    private boolean validatePath(String path) {
        if (path == null) return false;
        // Must start with /memories
        if (!path.startsWith(MEMORIES_PREFIX)) return false;
        // Prevent path traversal
        if (path.contains("..")) return false;
        return true;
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
