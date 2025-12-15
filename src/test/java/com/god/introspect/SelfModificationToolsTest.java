package com.god.introspect;

import com.god.core.Compiler;
import com.god.core.Deployer;
import com.god.llm.tool.DefaultToolRegistry;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Self-Modification Tools Tests")
class SelfModificationToolsTest {

    private Path tempDir;
    private SelfModificationTools tools;
    private DefaultToolRegistry registry;

    @BeforeEach
    void setUp() throws IOException {
        tempDir = Files.createTempDirectory("selfmod-test");
        Compiler compiler = new Compiler(tempDir);
        Deployer deployer = new Deployer(compiler);
        tools = new SelfModificationTools(compiler, deployer, tempDir);
        registry = new DefaultToolRegistry();
        tools.registerWith(registry);
    }

    @AfterEach
    void tearDown() throws IOException {
        // Clean up temp directory
        if (tempDir != null && Files.exists(tempDir)) {
            Files.walk(tempDir)
                .sorted((a, b) -> b.compareTo(a))
                .forEach(p -> {
                    try { Files.delete(p); } catch (IOException ignored) {}
                });
        }
    }

    @Test
    @DisplayName("compile_code tool is registered")
    void compileCodeToolIsRegistered() {
        assertTrue(registry.getDefinitions().stream()
            .anyMatch(d -> d.name().equals("compile_code")));
    }

    @Test
    @DisplayName("deploy_class tool is registered")
    void deployClassToolIsRegistered() {
        assertTrue(registry.getDefinitions().stream()
            .anyMatch(d -> d.name().equals("deploy_class")));
    }

    @Test
    @DisplayName("read_file tool is registered")
    void readFileToolIsRegistered() {
        assertTrue(registry.getDefinitions().stream()
            .anyMatch(d -> d.name().equals("read_file")));
    }

    @Test
    @DisplayName("write_file tool is registered")
    void writeFileToolIsRegistered() {
        assertTrue(registry.getDefinitions().stream()
            .anyMatch(d -> d.name().equals("write_file")));
    }

    @Test
    @DisplayName("compile_code compiles valid Java source")
    void compileCodeCompilesValidSource() {
        String source = """
            package test;
            public class Hello {
                public String greet() {
                    return "Hello, World!";
                }
            }
            """;

        ToolUse use = new ToolUse("test-1", "compile_code", Map.of(
            "class_name", "test.Hello",
            "source", source
        ));

        ToolResult result = registry.execute(use);

        assertFalse(result.isError(), "Expected success but got: " + result.content());
        assertTrue(result.content().contains("success"));
        assertTrue(result.content().contains("test.Hello"));
    }

    @Test
    @DisplayName("compile_code returns error for invalid source")
    void compileCodeReturnsErrorForInvalidSource() {
        String invalidSource = """
            package test;
            public class Bad {
                public void broken() {
                    this is not valid java;
                }
            }
            """;

        ToolUse use = new ToolUse("test-2", "compile_code", Map.of(
            "class_name", "test.Bad",
            "source", invalidSource
        ));

        ToolResult result = registry.execute(use);

        assertTrue(result.isError() || result.content().contains("error"));
    }

    @Test
    @DisplayName("deploy_class deploys compiled class")
    void deployClassDeploysCompiledClass() {
        // First compile
        String source = """
            package test;
            public class Deployable {
                public static String getMessage() {
                    return "Deployed!";
                }
            }
            """;

        ToolUse compileUse = new ToolUse("test-3", "compile_code", Map.of(
            "class_name", "test.Deployable",
            "source", source
        ));
        registry.execute(compileUse);

        // Then deploy
        ToolUse deployUse = new ToolUse("test-4", "deploy_class", Map.of(
            "class_name", "test.Deployable"
        ));

        ToolResult result = registry.execute(deployUse);

        assertFalse(result.isError(), "Expected success but got: " + result.content());
        assertTrue(result.content().contains("success") || result.content().contains("deployed"));
    }

    @Test
    @DisplayName("write_file writes content to file")
    void writeFileWritesContent() throws IOException {
        String content = "Hello, file!";
        Path targetFile = tempDir.resolve("test-write.txt");

        ToolUse use = new ToolUse("test-5", "write_file", Map.of(
            "path", targetFile.toString(),
            "content", content
        ));

        ToolResult result = registry.execute(use);

        assertFalse(result.isError(), "Expected success but got: " + result.content());
        assertTrue(Files.exists(targetFile));
        assertEquals(content, Files.readString(targetFile));
    }

    @Test
    @DisplayName("read_file reads existing file")
    void readFileReadsExistingFile() throws IOException {
        String content = "Content to read";
        Path file = tempDir.resolve("test-read.txt");
        Files.writeString(file, content);

        ToolUse use = new ToolUse("test-6", "read_file", Map.of(
            "path", file.toString()
        ));

        ToolResult result = registry.execute(use);

        assertFalse(result.isError(), "Expected success but got: " + result.content());
        assertTrue(result.content().contains(content));
    }

    @Test
    @DisplayName("read_file returns error for non-existent file")
    void readFileReturnsErrorForNonExistent() {
        ToolUse use = new ToolUse("test-7", "read_file", Map.of(
            "path", tempDir.resolve("does-not-exist.txt").toString()
        ));

        ToolResult result = registry.execute(use);

        assertTrue(result.isError());
    }

    @Test
    @DisplayName("write_file creates parent directories")
    void writeFileCreatesParentDirs() throws IOException {
        String content = "Nested content";
        Path targetFile = tempDir.resolve("a/b/c/nested.txt");

        ToolUse use = new ToolUse("test-8", "write_file", Map.of(
            "path", targetFile.toString(),
            "content", content
        ));

        ToolResult result = registry.execute(use);

        assertFalse(result.isError(), "Expected success but got: " + result.content());
        assertTrue(Files.exists(targetFile));
    }

    @Test
    @DisplayName("list_compiled_classes shows compiled classes")
    void listCompiledClassesShowsClasses() {
        // Compile a class first
        String source = """
            package test;
            public class Listed {
                public void method() {}
            }
            """;

        ToolUse compileUse = new ToolUse("test-9", "compile_code", Map.of(
            "class_name", "test.Listed",
            "source", source
        ));
        registry.execute(compileUse);

        // List compiled classes
        ToolUse listUse = new ToolUse("test-10", "list_compiled_classes", Map.of());
        ToolResult result = registry.execute(listUse);

        assertFalse(result.isError());
        assertTrue(result.content().contains("test.Listed"));
    }
}
