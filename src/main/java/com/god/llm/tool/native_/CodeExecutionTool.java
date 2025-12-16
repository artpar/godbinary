package com.god.llm.tool.native_;

import com.god.core.CompileResult;
import com.god.core.Compiler;
import com.god.core.DeployResult;
import com.god.core.Deployer;
import com.god.llm.tool.ToolDefinition;
import com.god.llm.tool.ToolRegistry;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

/**
 * Code execution tool for compiling and running Java code.
 * Leverages the existing Compiler and Deployer infrastructure.
 */
public class CodeExecutionTool {
    private static final Logger log = LoggerFactory.getLogger(CodeExecutionTool.class);

    private final Compiler compiler;
    private final Deployer deployer;

    public CodeExecutionTool(Compiler compiler, Deployer deployer) {
        this.compiler = compiler;
        this.deployer = deployer;
    }

    /**
     * Get the tool definition.
     */
    public ToolDefinition getDefinition() {
        return ToolDefinition.builder("code_execution")
            .description("Compile and execute Java code. " +
                "The code is compiled, deployed to the JVM, and then executed. " +
                "By default, executes the main(String[] args) method. " +
                "Output from System.out and System.err is captured.")
            .property("code", "string", "Complete Java source code including package declaration and class")
            .property("class_name", "string", "Fully qualified class name (e.g., 'com.example.MyClass')")
            .property("method", "string", "Method to execute (default: 'main')")
            .property("args", "array", "Arguments to pass to the method (for main: String[], for others: converted to appropriate types)")
            .required("code", "class_name")
            .build();
    }

    /**
     * Register this tool with a registry.
     */
    public void registerWith(ToolRegistry registry) {
        registry.register(getDefinition(), this::execute);
    }

    /**
     * Execute Java code.
     */
    public ToolResult execute(ToolUse use) {
        String code = use.getString("code");
        String className = use.getString("class_name");
        String methodName = use.getString("method");

        if (code == null || code.isBlank()) {
            return ToolResult.error(use.id(), "code is required");
        }
        if (className == null || className.isBlank()) {
            return ToolResult.error(use.id(), "class_name is required");
        }
        if (methodName == null || methodName.isBlank()) {
            methodName = "main";
        }

        log.info("Executing Java code: {} method {}", className, methodName);

        // Capture stdout and stderr
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        ByteArrayOutputStream stdoutCapture = new ByteArrayOutputStream();
        ByteArrayOutputStream stderrCapture = new ByteArrayOutputStream();

        try {
            // Step 1: Compile
            CompileResult compileResult = compiler.compile(className, code);
            if (!compileResult.success()) {
                return ToolResult.success(use.id(), buildResult(
                    "",
                    "Compilation failed: " + String.join("\n", compileResult.errors()),
                    1
                ));
            }

            byte[] bytecode = compileResult.bytecode();

            // Step 2: Deploy
            DeployResult deployResult;
            if (deployer.isDeployed(className)) {
                deployResult = deployer.redefineClass(className, bytecode);
            } else {
                // Check if class exists in system classloader
                boolean existsInSystem = false;
                try {
                    Class.forName(className);
                    existsInSystem = true;
                } catch (ClassNotFoundException ignored) {}

                if (existsInSystem) {
                    deployResult = deployer.redefineClass(className, bytecode);
                } else {
                    deployResult = deployer.defineClass(className, bytecode);
                }
            }

            if (!deployResult.success()) {
                return ToolResult.success(use.id(), buildResult(
                    "",
                    "Deployment failed: " + deployResult.error(),
                    1
                ));
            }

            Class<?> loadedClass = deployResult.loadedClass();

            // Step 3: Execute
            System.setOut(new PrintStream(stdoutCapture, true, StandardCharsets.UTF_8));
            System.setErr(new PrintStream(stderrCapture, true, StandardCharsets.UTF_8));

            int returnCode = 0;
            try {
                if ("main".equals(methodName)) {
                    // Execute main method
                    Method mainMethod = loadedClass.getMethod("main", String[].class);
                    String[] args = extractStringArgs(use);
                    mainMethod.invoke(null, (Object) args);
                } else {
                    // Execute specified method (no-arg for simplicity)
                    Method method = findMethod(loadedClass, methodName);
                    if (method == null) {
                        return ToolResult.success(use.id(), buildResult(
                            "",
                            "Method not found: " + methodName,
                            1
                        ));
                    }

                    if (java.lang.reflect.Modifier.isStatic(method.getModifiers())) {
                        method.invoke(null);
                    } else {
                        Object instance = loadedClass.getDeclaredConstructor().newInstance();
                        method.invoke(instance);
                    }
                }
            } catch (Exception e) {
                returnCode = 1;
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                stderrCapture.write(("Exception: " + cause.getClass().getName() + ": " + cause.getMessage() + "\n").getBytes(StandardCharsets.UTF_8));

                // Print stack trace to stderr
                cause.printStackTrace(new PrintStream(stderrCapture, true, StandardCharsets.UTF_8));
            }

            String stdout = stdoutCapture.toString(StandardCharsets.UTF_8);
            String stderr = stderrCapture.toString(StandardCharsets.UTF_8);

            // Include compilation warnings if any
            if (!compileResult.warnings().isEmpty()) {
                stderr = "Compilation warnings:\n" + String.join("\n", compileResult.warnings()) + "\n\n" + stderr;
            }

            log.info("Code execution completed with return code {}", returnCode);
            return ToolResult.success(use.id(), buildResult(stdout, stderr, returnCode));

        } catch (Exception e) {
            log.error("Code execution failed", e);
            return ToolResult.error(use.id(), e);
        } finally {
            // Restore stdout and stderr
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
    }

    private String[] extractStringArgs(ToolUse use) {
        Object argsObj = use.input().get("args");
        if (argsObj instanceof java.util.List<?> list) {
            return list.stream()
                .map(Object::toString)
                .toArray(String[]::new);
        }
        return new String[0];
    }

    private Method findMethod(Class<?> clazz, String methodName) {
        // First try no-arg method
        try {
            return clazz.getMethod(methodName);
        } catch (NoSuchMethodException ignored) {}

        // Try declared methods (including private)
        for (Method m : clazz.getDeclaredMethods()) {
            if (m.getName().equals(methodName) && m.getParameterCount() == 0) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private String buildResult(String stdout, String stderr, int returnCode) {
        return String.format(
            "{\"stdout\":%s,\"stderr\":%s,\"return_code\":%d}",
            escapeJsonString(stdout.trim()),
            escapeJsonString(stderr.trim()),
            returnCode
        );
    }

    private String escapeJsonString(String s) {
        if (s == null || s.isEmpty()) return "\"\"";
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
}
