package com.god.llm.tool.native_;

import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TextEditorToolTest {

    @TempDir
    Path tempDir;

    private TextEditorTool editor;

    @BeforeEach
    void setUp() {
        editor = new TextEditorTool(tempDir);
    }

    // === View Tests ===

    @Test
    void viewFile() throws IOException {
        Path file = tempDir.resolve("test.txt");
        Files.writeString(file, "Line 1\nLine 2\nLine 3\n");

        ToolUse use = new ToolUse("test-1", "str_replace_based_edit_tool", Map.of(
            "command", "view",
            "path", file.toString()
        ));
        ToolResult result = editor.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Line 1"));
        assertTrue(result.content().contains("Line 2"));
        assertTrue(result.content().contains("Line 3"));
        // Should have line numbers
        assertTrue(result.content().contains("1\t"));
        assertTrue(result.content().contains("2\t"));
    }

    @Test
    void viewFileWithRange() throws IOException {
        Path file = tempDir.resolve("test.txt");
        Files.writeString(file, "Line 1\nLine 2\nLine 3\nLine 4\nLine 5\n");

        ToolUse use = new ToolUse("test-2", "str_replace_based_edit_tool", Map.of(
            "command", "view",
            "path", file.toString(),
            "view_range", List.of(2, 4)
        ));
        ToolResult result = editor.execute(use);

        assertFalse(result.isError());
        assertFalse(result.content().contains("Line 1"));
        assertTrue(result.content().contains("Line 2"));
        assertTrue(result.content().contains("Line 3"));
        assertTrue(result.content().contains("Line 4"));
        assertFalse(result.content().contains("Line 5"));
    }

    @Test
    void viewNonExistentFile() {
        ToolUse use = new ToolUse("test-3", "str_replace_based_edit_tool", Map.of(
            "command", "view",
            "path", tempDir.resolve("nonexistent.txt").toString()
        ));
        ToolResult result = editor.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("File not found"));
    }

    @Test
    void viewDirectory() throws IOException {
        Path subdir = tempDir.resolve("subdir");
        Files.createDirectories(subdir);
        Files.writeString(subdir.resolve("file1.txt"), "content1");
        Files.writeString(subdir.resolve("file2.txt"), "content2");

        ToolUse use = new ToolUse("test-4", "str_replace_based_edit_tool", Map.of(
            "command", "view",
            "path", subdir.toString()
        ));
        ToolResult result = editor.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Directory:"));
        assertTrue(result.content().contains("file1.txt"));
        assertTrue(result.content().contains("file2.txt"));
    }

    // === Create Tests ===

    @Test
    void createFile() {
        ToolUse use = new ToolUse("test-5", "str_replace_based_edit_tool", Map.of(
            "command", "create",
            "path", tempDir.resolve("new.txt").toString(),
            "file_text", "Hello World!"
        ));
        ToolResult result = editor.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("success\":true"));
        assertTrue(Files.exists(tempDir.resolve("new.txt")));
    }

    @Test
    void createFileWithNestedDir() {
        ToolUse use = new ToolUse("test-6", "str_replace_based_edit_tool", Map.of(
            "command", "create",
            "path", tempDir.resolve("a/b/c/new.txt").toString(),
            "file_text", "Nested content"
        ));
        ToolResult result = editor.execute(use);

        assertFalse(result.isError());
        assertTrue(Files.exists(tempDir.resolve("a/b/c/new.txt")));
    }

    @Test
    void createFileAlreadyExists() throws IOException {
        Path file = tempDir.resolve("existing.txt");
        Files.writeString(file, "original content");

        ToolUse use = new ToolUse("test-7", "str_replace_based_edit_tool", Map.of(
            "command", "create",
            "path", file.toString(),
            "file_text", "new content"
        ));
        ToolResult result = editor.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("already exists"));
        // Original content should be unchanged
        assertEquals("original content", Files.readString(file));
    }

    // === str_replace Tests ===

    @Test
    void strReplace() throws IOException {
        Path file = tempDir.resolve("test.txt");
        Files.writeString(file, "Hello World!");

        ToolUse use = new ToolUse("test-8", "str_replace_based_edit_tool", Map.of(
            "command", "str_replace",
            "path", file.toString(),
            "old_str", "World",
            "new_str", "Universe"
        ));
        ToolResult result = editor.execute(use);

        assertFalse(result.isError());
        assertEquals("Hello Universe!", Files.readString(file));
    }

    @Test
    void strReplaceNotUnique() throws IOException {
        Path file = tempDir.resolve("test.txt");
        Files.writeString(file, "Hello World World!");

        ToolUse use = new ToolUse("test-9", "str_replace_based_edit_tool", Map.of(
            "command", "str_replace",
            "path", file.toString(),
            "old_str", "World",
            "new_str", "Universe"
        ));
        ToolResult result = editor.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("appears 2 times"));
    }

    @Test
    void strReplaceNotFound() throws IOException {
        Path file = tempDir.resolve("test.txt");
        Files.writeString(file, "Hello World!");

        ToolUse use = new ToolUse("test-10", "str_replace_based_edit_tool", Map.of(
            "command", "str_replace",
            "path", file.toString(),
            "old_str", "Galaxy",
            "new_str", "Universe"
        ));
        ToolResult result = editor.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("not found"));
    }

    @Test
    void strReplaceMultiline() throws IOException {
        Path file = tempDir.resolve("test.txt");
        Files.writeString(file, "function foo() {\n    return 1;\n}");

        ToolUse use = new ToolUse("test-11", "str_replace_based_edit_tool", Map.of(
            "command", "str_replace",
            "path", file.toString(),
            "old_str", "return 1;",
            "new_str", "return 42;"
        ));
        ToolResult result = editor.execute(use);

        assertFalse(result.isError());
        String content = Files.readString(file);
        assertTrue(content.contains("return 42;"));
        assertFalse(content.contains("return 1;"));
    }

    // === Insert Tests ===

    @Test
    void insertAtStart() throws IOException {
        Path file = tempDir.resolve("test.txt");
        Files.writeString(file, "Line 1\nLine 2\nLine 3\n");

        ToolUse use = new ToolUse("test-12", "str_replace_based_edit_tool", Map.of(
            "command", "insert",
            "path", file.toString(),
            "insert_line", 0,
            "new_str", "Line 0"
        ));
        ToolResult result = editor.execute(use);

        assertFalse(result.isError());
        List<String> lines = Files.readAllLines(file);
        assertEquals("Line 0", lines.get(0));
        assertEquals("Line 1", lines.get(1));
    }

    @Test
    void insertInMiddle() throws IOException {
        Path file = tempDir.resolve("test.txt");
        Files.writeString(file, "Line 1\nLine 2\nLine 3\n");

        ToolUse use = new ToolUse("test-13", "str_replace_based_edit_tool", Map.of(
            "command", "insert",
            "path", file.toString(),
            "insert_line", 2,
            "new_str", "Line 2.5"
        ));
        ToolResult result = editor.execute(use);

        assertFalse(result.isError());
        List<String> lines = Files.readAllLines(file);
        assertEquals("Line 1", lines.get(0));
        assertEquals("Line 2", lines.get(1));
        assertEquals("Line 2.5", lines.get(2));
        assertEquals("Line 3", lines.get(3));
    }

    @Test
    void insertMultipleLines() throws IOException {
        Path file = tempDir.resolve("test.txt");
        Files.writeString(file, "Line 1\nLine 4\n");

        ToolUse use = new ToolUse("test-14", "str_replace_based_edit_tool", Map.of(
            "command", "insert",
            "path", file.toString(),
            "insert_line", 1,
            "new_str", "Line 2\nLine 3"
        ));
        ToolResult result = editor.execute(use);

        assertFalse(result.isError());
        List<String> lines = Files.readAllLines(file);
        assertEquals(4, lines.size());
        assertEquals("Line 2", lines.get(1));
        assertEquals("Line 3", lines.get(2));
    }

    // === Error Cases ===

    @Test
    void unknownCommand() {
        ToolUse use = new ToolUse("test-15", "str_replace_based_edit_tool", Map.of(
            "command", "unknown",
            "path", tempDir.resolve("test.txt").toString()
        ));
        ToolResult result = editor.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("Unknown command"));
    }

    @Test
    void missingCommand() {
        ToolUse use = new ToolUse("test-16", "str_replace_based_edit_tool", Map.of(
            "path", tempDir.resolve("test.txt").toString()
        ));
        ToolResult result = editor.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("command is required"));
    }

    @Test
    void missingPath() {
        ToolUse use = new ToolUse("test-17", "str_replace_based_edit_tool", Map.of(
            "command", "view"
        ));
        ToolResult result = editor.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("path is required"));
    }
}
