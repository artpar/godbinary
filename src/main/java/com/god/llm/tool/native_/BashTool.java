package com.god.llm.tool.native_;

import com.god.llm.tool.ToolDefinition;
import com.god.llm.tool.ToolRegistry;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Bash tool for executing shell commands.
 * Maintains a persistent working directory per instance.
 */
public class BashTool {
    private static final Logger log = LoggerFactory.getLogger(BashTool.class);

    private static final int DEFAULT_TIMEOUT_SECONDS = 120;

    private Path workingDirectory;
    private final int timeoutSeconds;

    public BashTool() {
        this(Path.of(System.getProperty("user.dir")), DEFAULT_TIMEOUT_SECONDS);
    }

    public BashTool(Path workingDirectory) {
        this(workingDirectory, DEFAULT_TIMEOUT_SECONDS);
    }

    public BashTool(Path workingDirectory, int timeoutSeconds) {
        this.workingDirectory = workingDirectory;
        this.timeoutSeconds = timeoutSeconds;
    }

    /**
     * Get the tool definition.
     */
    public ToolDefinition getDefinition() {
        return ToolDefinition.builder("bash")
            .description("Execute shell commands in a persistent bash session. " +
                "The session maintains working directory state between calls.")
            .property("command", "string", "The bash command to execute")
            .property("restart", "boolean", "Reset the session (restore working directory to default)")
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
     * Execute a bash command.
     */
    public ToolResult execute(ToolUse use) {
        String command = use.getString("command");
        Boolean restart = use.getBoolean("restart");

        if (command == null || command.isBlank()) {
            return ToolResult.error(use.id(), "command is required");
        }

        // Handle restart
        if (Boolean.TRUE.equals(restart)) {
            workingDirectory = Path.of(System.getProperty("user.dir"));
            log.info("Bash session restarted, working directory: {}", workingDirectory);
        }

        log.info("Executing bash command in {}: {}", workingDirectory, truncate(command, 100));

        try {
            // Build the process
            ProcessBuilder pb = new ProcessBuilder("/bin/bash", "-c", command);
            pb.directory(workingDirectory.toFile());
            pb.redirectErrorStream(false);

            // Add environment to preserve working directory changes via cd
            // We wrap the command to capture the final working directory
            String wrappedCommand = command + "; echo \"__PWD__:$(pwd)\"";
            pb = new ProcessBuilder("/bin/bash", "-c", wrappedCommand);
            pb.directory(workingDirectory.toFile());

            Process process = pb.start();

            // Read stdout and stderr concurrently
            StringBuilder stdout = new StringBuilder();
            StringBuilder stderr = new StringBuilder();

            Thread stdoutReader = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        stdout.append(line).append("\n");
                    }
                } catch (IOException e) {
                    log.warn("Error reading stdout", e);
                }
            });

            Thread stderrReader = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getErrorStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        stderr.append(line).append("\n");
                    }
                } catch (IOException e) {
                    log.warn("Error reading stderr", e);
                }
            });

            stdoutReader.start();
            stderrReader.start();

            // Wait for process with timeout
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);

            if (!finished) {
                process.destroyForcibly();
                return ToolResult.error(use.id(),
                    "Command timed out after " + timeoutSeconds + " seconds");
            }

            // Wait for readers to finish
            stdoutReader.join(1000);
            stderrReader.join(1000);

            int exitCode = process.exitValue();

            // Extract the final working directory from output
            String output = stdout.toString();
            String pwdMarker = "__PWD__:";
            int pwdIndex = output.lastIndexOf(pwdMarker);
            if (pwdIndex >= 0) {
                String pwd = output.substring(pwdIndex + pwdMarker.length()).trim();
                if (!pwd.isEmpty()) {
                    workingDirectory = Path.of(pwd);
                }
                // Remove the __PWD__ line from output
                output = output.substring(0, pwdIndex);
            }

            // Build JSON response
            String result = String.format(
                "{\"stdout\":%s,\"stderr\":%s,\"exit_code\":%d}",
                escapeJsonString(output.trim()),
                escapeJsonString(stderr.toString().trim()),
                exitCode
            );

            log.info("Bash command completed with exit code {}", exitCode);
            return ToolResult.success(use.id(), result);

        } catch (Exception e) {
            log.error("Failed to execute bash command", e);
            return ToolResult.error(use.id(), e);
        }
    }

    /**
     * Get the current working directory.
     */
    public Path getWorkingDirectory() {
        return workingDirectory;
    }

    private String escapeJsonString(String s) {
        if (s == null) return "\"\"";
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append("\"");
        return sb.toString();
    }

    private String truncate(String s, int maxLen) {
        if (s == null || s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "...";
    }
}
