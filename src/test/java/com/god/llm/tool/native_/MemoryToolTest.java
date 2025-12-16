package com.god.llm.tool.native_;

import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import com.god.session.SQLiteSessionStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MemoryToolTest {

    @TempDir
    Path tempDir;

    private SQLiteSessionStore sessionStore;
    private MemoryTool memoryTool;

    @BeforeEach
    void setUp() throws Exception {
        SQLiteSessionStore.setSessionsDir(tempDir);
        sessionStore = SQLiteSessionStore.create("test-session");
        memoryTool = new MemoryTool(sessionStore);
    }

    @AfterEach
    void tearDown() {
        if (sessionStore != null) {
            sessionStore.close();
        }
    }

    // === View Tests ===

    @Test
    void viewEmptyDirectory() {
        ToolUse use = new ToolUse("test-1", "memory", Map.of(
            "command", "view",
            "path", "/memories"
        ));
        ToolResult result = memoryTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Directory:"));
        assertTrue(result.content().contains("(empty)"));
    }

    @Test
    void viewDirectoryWithFiles() {
        // Create some memories first
        sessionStore.saveMemory("/memories/notes.txt", "Some notes");
        sessionStore.saveMemory("/memories/todo.txt", "Some todos");

        ToolUse use = new ToolUse("test-2", "memory", Map.of(
            "command", "view",
            "path", "/memories"
        ));
        ToolResult result = memoryTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("notes.txt"));
        assertTrue(result.content().contains("todo.txt"));
    }

    @Test
    void viewFile() {
        sessionStore.saveMemory("/memories/notes.txt", "Line 1\nLine 2\nLine 3");

        ToolUse use = new ToolUse("test-3", "memory", Map.of(
            "command", "view",
            "path", "/memories/notes.txt"
        ));
        ToolResult result = memoryTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Line 1"));
        assertTrue(result.content().contains("Line 2"));
        assertTrue(result.content().contains("Line 3"));
    }

    @Test
    void viewFileWithRange() {
        sessionStore.saveMemory("/memories/notes.txt", "Line 1\nLine 2\nLine 3\nLine 4\nLine 5");

        ToolUse use = new ToolUse("test-4", "memory", Map.of(
            "command", "view",
            "path", "/memories/notes.txt",
            "view_range", List.of(2, 4)
        ));
        ToolResult result = memoryTool.execute(use);

        assertFalse(result.isError());
        assertFalse(result.content().contains("\tLine 1\n"));
        assertTrue(result.content().contains("Line 2"));
        assertTrue(result.content().contains("Line 4"));
        assertFalse(result.content().contains("\tLine 5\n"));
    }

    @Test
    void viewNonExistent() {
        ToolUse use = new ToolUse("test-5", "memory", Map.of(
            "command", "view",
            "path", "/memories/nonexistent.txt"
        ));
        ToolResult result = memoryTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("not found"));
    }

    // === Create Tests ===

    @Test
    void createMemory() {
        ToolUse use = new ToolUse("test-6", "memory", Map.of(
            "command", "create",
            "path", "/memories/new.txt",
            "file_text", "Hello World"
        ));
        ToolResult result = memoryTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("success\":true"));
        assertEquals("Hello World", sessionStore.loadMemory("/memories/new.txt"));
    }

    @Test
    void createMemoryAlreadyExists() {
        sessionStore.saveMemory("/memories/existing.txt", "original");

        ToolUse use = new ToolUse("test-7", "memory", Map.of(
            "command", "create",
            "path", "/memories/existing.txt",
            "file_text", "new content"
        ));
        ToolResult result = memoryTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("already exists"));
        assertEquals("original", sessionStore.loadMemory("/memories/existing.txt"));
    }

    @Test
    void createMemoryInvalidPath() {
        ToolUse use = new ToolUse("test-8", "memory", Map.of(
            "command", "create",
            "path", "/invalid/path.txt",
            "file_text", "content"
        ));
        ToolResult result = memoryTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("Invalid path"));
    }

    // === str_replace Tests ===

    @Test
    void strReplaceMemory() {
        sessionStore.saveMemory("/memories/notes.txt", "Hello World");

        ToolUse use = new ToolUse("test-9", "memory", Map.of(
            "command", "str_replace",
            "path", "/memories/notes.txt",
            "old_str", "World",
            "new_str", "Universe"
        ));
        ToolResult result = memoryTool.execute(use);

        assertFalse(result.isError());
        assertEquals("Hello Universe", sessionStore.loadMemory("/memories/notes.txt"));
    }

    @Test
    void strReplaceNotUnique() {
        sessionStore.saveMemory("/memories/notes.txt", "World World");

        ToolUse use = new ToolUse("test-10", "memory", Map.of(
            "command", "str_replace",
            "path", "/memories/notes.txt",
            "old_str", "World",
            "new_str", "Universe"
        ));
        ToolResult result = memoryTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("appears 2 times"));
    }

    // === Insert Tests ===

    @Test
    void insertIntoMemory() {
        sessionStore.saveMemory("/memories/notes.txt", "Line 1\nLine 3");

        ToolUse use = new ToolUse("test-11", "memory", Map.of(
            "command", "insert",
            "path", "/memories/notes.txt",
            "insert_line", 1,
            "new_str", "Line 2"
        ));
        ToolResult result = memoryTool.execute(use);

        assertFalse(result.isError());
        String content = sessionStore.loadMemory("/memories/notes.txt");
        assertTrue(content.contains("Line 1\nLine 2\nLine 3"));
    }

    // === Delete Tests ===

    @Test
    void deleteMemory() {
        sessionStore.saveMemory("/memories/notes.txt", "content");

        ToolUse use = new ToolUse("test-12", "memory", Map.of(
            "command", "delete",
            "path", "/memories/notes.txt"
        ));
        ToolResult result = memoryTool.execute(use);

        assertFalse(result.isError());
        assertNull(sessionStore.loadMemory("/memories/notes.txt"));
    }

    @Test
    void deleteNonExistent() {
        ToolUse use = new ToolUse("test-13", "memory", Map.of(
            "command", "delete",
            "path", "/memories/nonexistent.txt"
        ));
        ToolResult result = memoryTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("not found"));
    }

    // === Rename Tests ===

    @Test
    void renameMemory() {
        sessionStore.saveMemory("/memories/old.txt", "content");

        ToolUse use = new ToolUse("test-14", "memory", Map.of(
            "command", "rename",
            "old_path", "/memories/old.txt",
            "new_path", "/memories/new.txt"
        ));
        ToolResult result = memoryTool.execute(use);

        assertFalse(result.isError());
        assertNull(sessionStore.loadMemory("/memories/old.txt"));
        assertEquals("content", sessionStore.loadMemory("/memories/new.txt"));
    }

    @Test
    void renameToExisting() {
        sessionStore.saveMemory("/memories/old.txt", "old content");
        sessionStore.saveMemory("/memories/new.txt", "new content");

        ToolUse use = new ToolUse("test-15", "memory", Map.of(
            "command", "rename",
            "old_path", "/memories/old.txt",
            "new_path", "/memories/new.txt"
        ));
        ToolResult result = memoryTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("already exists"));
    }

    // === Path Validation Tests ===

    @Test
    void pathTraversalPrevented() {
        ToolUse use = new ToolUse("test-16", "memory", Map.of(
            "command", "view",
            "path", "/memories/../etc/passwd"
        ));
        ToolResult result = memoryTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("Invalid path"));
    }

    @Test
    void invalidPathPrefix() {
        ToolUse use = new ToolUse("test-17", "memory", Map.of(
            "command", "view",
            "path", "/other/path.txt"
        ));
        ToolResult result = memoryTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("Invalid path"));
    }
}
