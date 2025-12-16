package com.god.llm.tool.native_;

import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BashToolTest {

    @TempDir
    Path tempDir;

    private BashTool bashTool;

    @BeforeEach
    void setUp() {
        bashTool = new BashTool(tempDir, 30);
    }

    @Test
    void echoCommand() {
        ToolUse use = new ToolUse("test-1", "bash", Map.of("command", "echo 'Hello World'"));
        ToolResult result = bashTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Hello World"));
        assertTrue(result.content().contains("\"exit_code\":0"));
    }

    @Test
    void pwdCommand() {
        ToolUse use = new ToolUse("test-2", "bash", Map.of("command", "pwd"));
        ToolResult result = bashTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("\"exit_code\":0"));
    }

    @Test
    void failingCommand() {
        ToolUse use = new ToolUse("test-3", "bash", Map.of("command", "exit 1"));
        ToolResult result = bashTool.execute(use);

        assertFalse(result.isError()); // The tool itself succeeds, just reports exit code
        assertTrue(result.content().contains("\"exit_code\":1"));
    }

    @Test
    void stderrCapture() {
        ToolUse use = new ToolUse("test-4", "bash", Map.of("command", "echo 'error message' >&2"));
        ToolResult result = bashTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("error message"));
        assertTrue(result.content().contains("\"stderr\""));
    }

    @Test
    void missingCommandError() {
        ToolUse use = new ToolUse("test-5", "bash", Map.of());
        ToolResult result = bashTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("command is required"));
    }

    @Test
    void emptyCommandError() {
        ToolUse use = new ToolUse("test-6", "bash", Map.of("command", ""));
        ToolResult result = bashTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("command is required"));
    }

    @Test
    void workingDirectoryPersistence() {
        // First command: create a directory
        ToolUse use1 = new ToolUse("test-7a", "bash", Map.of("command", "mkdir -p subdir"));
        ToolResult result1 = bashTool.execute(use1);
        assertFalse(result1.isError());

        // Second command: cd into directory
        ToolUse use2 = new ToolUse("test-7b", "bash", Map.of("command", "cd subdir && pwd"));
        ToolResult result2 = bashTool.execute(use2);
        assertFalse(result2.isError());
        assertTrue(result2.content().contains("subdir"));

        // Check working directory was updated
        assertTrue(bashTool.getWorkingDirectory().toString().contains("subdir"));
    }

    @Test
    void restartSession() {
        // Change directory
        ToolUse use1 = new ToolUse("test-8a", "bash", Map.of("command", "mkdir -p subdir && cd subdir"));
        bashTool.execute(use1);

        // Restart and verify working directory is reset
        ToolUse use2 = new ToolUse("test-8b", "bash", Map.of(
            "command", "pwd",
            "restart", true
        ));
        bashTool.execute(use2);

        // After restart, should not be in subdir anymore
        assertFalse(bashTool.getWorkingDirectory().toString().contains("subdir"));
    }

    @Test
    void multilineOutput() {
        ToolUse use = new ToolUse("test-9", "bash", Map.of("command", "echo 'line1'; echo 'line2'; echo 'line3'"));
        ToolResult result = bashTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("line1"));
        assertTrue(result.content().contains("line2"));
        assertTrue(result.content().contains("line3"));
    }

    @Test
    void specialCharactersInOutput() {
        ToolUse use = new ToolUse("test-10", "bash", Map.of("command", "echo 'quotes: \"hello\" and backslash: \\\\'"));
        ToolResult result = bashTool.execute(use);

        assertFalse(result.isError());
        // The output should be properly escaped in JSON
        assertTrue(result.content().contains("stdout"));
    }
}
