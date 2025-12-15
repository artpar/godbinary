package com.god.introspect;

import com.god.core.CompileResult;
import com.god.core.Compiler;
import com.god.core.DeployResult;
import com.god.core.Deployer;
import com.god.llm.tool.ToolDefinition;
import com.god.llm.tool.ToolRegistry;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import com.god.session.SessionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Tools for self-modification: compiling code, deploying classes, file I/O.
 * Pure tool implementations - no LLM dependency.
 */
public class SelfModificationTools {
    private static final Logger log = LoggerFactory.getLogger(SelfModificationTools.class);

    private final Compiler compiler;
    private final Deployer deployer;
    private final Path workingDir;
    private final Introspector introspector;
    private final SessionStore session;
    // Track compiled classes with their source for persistence
    private final Map<String, String> compiledSources = new HashMap<>();

    public SelfModificationTools(Compiler compiler, Deployer deployer, Path workingDir) {
        this(compiler, deployer, workingDir, null, null);
    }

    public SelfModificationTools(Compiler compiler, Deployer deployer, Path workingDir, Introspector introspector) {
        this(compiler, deployer, workingDir, introspector, null);
    }

    public SelfModificationTools(Compiler compiler, Deployer deployer, Path workingDir,
                                  Introspector introspector, SessionStore session) {
        this.compiler = compiler;
        this.deployer = deployer;
        this.workingDir = workingDir;
        this.introspector = introspector;
        this.session = session;
    }

    /**
     * Register all self-modification tools with the given registry.
     */
    public void registerWith(ToolRegistry registry) {
        registry.register(compileCodeTool(), this::compileCode);
        registry.register(deployClassTool(), this::deployClass);
        registry.register(readFileTool(), this::readFile);
        registry.register(writeFileTool(), this::writeFile);
        registry.register(listCompiledClassesTool(), this::listCompiledClasses);
    }

    // ==================== Tool Definitions ====================

    private ToolDefinition compileCodeTool() {
        return ToolDefinition.builder("compile_code")
            .description("Compile Java source code to bytecode. " +
                "The compiled class can then be deployed using deploy_class.")
            .property("class_name", "string", "Fully qualified class name (e.g., 'com.example.MyClass')")
            .property("source", "string", "Complete Java source code including package declaration")
            .required("class_name", "source")
            .build();
    }

    private ToolDefinition deployClassTool() {
        return ToolDefinition.builder("deploy_class")
            .description("Deploy a compiled class to the running JVM. " +
                "For new classes, defines them. For existing classes, redefines them.")
            .property("class_name", "string", "Fully qualified class name to deploy")
            .required("class_name")
            .build();
    }

    private ToolDefinition readFileTool() {
        return ToolDefinition.builder("read_file")
            .description("Read the contents of a file.")
            .property("path", "string", "Absolute or relative path to the file")
            .required("path")
            .build();
    }

    private ToolDefinition writeFileTool() {
        return ToolDefinition.builder("write_file")
            .description("Write content to a file. Creates parent directories if needed. " +
                "Overwrites existing file.")
            .property("path", "string", "Absolute or relative path to the file")
            .property("content", "string", "Content to write to the file")
            .required("path", "content")
            .build();
    }

    private ToolDefinition listCompiledClassesTool() {
        return ToolDefinition.builder("list_compiled_classes")
            .description("List all classes that have been compiled in this session.")
            .build();
    }

    // ==================== Tool Implementations ====================

    private ToolResult compileCode(ToolUse use) {
        try {
            String className = use.getString("class_name");
            String source = use.getString("source");

            if (className == null || className.isBlank()) {
                return ToolResult.error(use.id(), "class_name is required");
            }
            if (source == null || source.isBlank()) {
                return ToolResult.error(use.id(), "source is required");
            }

            log.info("Compiling class: {}", className);
            CompileResult result = compiler.compile(className, source);

            if (result.success()) {
                compiledSources.put(className, source);
                log.info("Compiled {} ({} bytes)", className, result.bytecode().length);
                StringBuilder response = new StringBuilder();
                response.append("{\"success\":true,\"class_name\":\"").append(className).append("\"");
                response.append(",\"bytecode_size\":").append(result.bytecode().length);
                if (!result.warnings().isEmpty()) {
                    response.append(",\"warnings\":[");
                    boolean first = true;
                    for (String w : result.warnings()) {
                        if (!first) response.append(",");
                        first = false;
                        response.append("\"").append(escapeJson(w)).append("\"");
                    }
                    response.append("]");
                }
                response.append("}");
                return ToolResult.success(use.id(), response.toString());
            } else {
                log.warn("Compilation failed for {}: {}", className, result.errors());
                StringBuilder response = new StringBuilder();
                response.append("{\"success\":false,\"errors\":[");
                boolean first = true;
                for (String e : result.errors()) {
                    if (!first) response.append(",");
                    first = false;
                    response.append("\"").append(escapeJson(e)).append("\"");
                }
                response.append("]}");
                return ToolResult.success(use.id(), response.toString());
            }
        } catch (Exception e) {
            log.error("Compile error for {}: {}", use.getString("class_name"), e.getMessage());
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult deployClass(ToolUse use) {
        try {
            String className = use.getString("class_name");

            if (className == null || className.isBlank()) {
                return ToolResult.error(use.id(), "class_name is required");
            }

            // Check if class was compiled
            if (!compiler.hasClassFile(className)) {
                return ToolResult.error(use.id(), "Class not compiled: " + className +
                    ". Use compile_code first.");
            }

            byte[] bytecode = compiler.readBytecode(className);

            // Try to find if class already exists - check both system classloader AND deployer
            boolean alreadyDeployed = deployer.isDeployed(className);
            Class<?> existing = null;
            if (!alreadyDeployed) {
                try {
                    existing = Class.forName(className);
                } catch (ClassNotFoundException ignored) {}
            }

            String action = (alreadyDeployed || existing != null) ? "redefine" : "define";
            log.info("Deploying class: {} ({})", className, action);

            DeployResult result;
            if (alreadyDeployed || existing != null) {
                result = deployer.redefineClass(className, bytecode);
            } else {
                result = deployer.defineClass(className, bytecode);
            }

            if (result.success()) {
                // Register deployed class with introspector so it appears in listings and is accessible
                if (introspector != null && result.loadedClass() != null) {
                    introspector.registerDeployedClass(result.loadedClass());
                }

                // Persist to session (source + bytecode)
                if (session != null) {
                    String source = compiledSources.get(className);
                    session.saveClass(className, action, source, bytecode);
                    log.info("Persisted {} to session ({} bytes source, {} bytes bytecode)",
                        className,
                        source != null ? source.length() : 0,
                        bytecode.length);
                }

                log.info("Deployed {} successfully", className);
                return ToolResult.success(use.id(),
                    "{\"success\":true,\"class_name\":\"" + className +
                    "\",\"action\":\"" + action + "\"}");
            } else {
                log.error("Deploy failed for {}: {}", className, result.error());
                return ToolResult.success(use.id(),
                    "{\"success\":false,\"error\":\"" + escapeJson(result.error()) + "\"}");
            }
        } catch (Exception e) {
            log.error("Deploy error for {}: {}", use.getString("class_name"), e.getMessage());
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult readFile(ToolUse use) {
        try {
            String pathStr = use.getString("path");
            if (pathStr == null || pathStr.isBlank()) {
                return ToolResult.error(use.id(), "path is required");
            }

            Path path = resolvePath(pathStr);
            if (!Files.exists(path)) {
                return ToolResult.error(use.id(), "File not found: " + path);
            }
            if (!Files.isRegularFile(path)) {
                return ToolResult.error(use.id(), "Not a regular file: " + path);
            }

            String content = Files.readString(path);
            return ToolResult.success(use.id(), content);
        } catch (IOException e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult writeFile(ToolUse use) {
        try {
            String pathStr = use.getString("path");
            String content = use.getString("content");

            if (pathStr == null || pathStr.isBlank()) {
                return ToolResult.error(use.id(), "path is required");
            }
            if (content == null) {
                content = "";
            }

            Path path = resolvePath(pathStr);

            // Create parent directories
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }

            Files.writeString(path, content);
            return ToolResult.success(use.id(),
                "{\"success\":true,\"path\":\"" + escapeJson(path.toString()) +
                "\",\"bytes_written\":" + content.length() + "}");
        } catch (IOException e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult listCompiledClasses(ToolUse use) {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (String className : compiledSources.keySet()) {
            if (!first) sb.append(",");
            first = false;
            sb.append("\"").append(className).append("\"");
        }
        sb.append("]");
        return ToolResult.success(use.id(), sb.toString());
    }

    // ==================== Helpers ====================

    private Path resolvePath(String pathStr) {
        Path path = Path.of(pathStr);
        if (path.isAbsolute()) {
            return path;
        }
        return workingDir.resolve(path);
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
