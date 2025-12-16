package com.god.llm.tool.native_;

import com.god.core.Compiler;
import com.god.core.Deployer;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CodeExecutionToolTest {

    @TempDir
    Path tempDir;

    private Compiler compiler;
    private Deployer deployer;
    private CodeExecutionTool codeExecutionTool;

    @BeforeEach
    void setUp() {
        compiler = new Compiler(tempDir);
        deployer = new Deployer(compiler);
        codeExecutionTool = new CodeExecutionTool(compiler, deployer);
    }

    // === Basic Execution Tests ===

    @Test
    void executeSimpleHelloWorld() {
        String code = """
            package test;
            public class HelloWorld {
                public static void main(String[] args) {
                    System.out.println("Hello, World!");
                }
            }
            """;

        ToolUse use = new ToolUse("test-1", "code_execution", Map.of(
            "code", code,
            "class_name", "test.HelloWorld"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Hello, World!"));
        assertTrue(result.content().contains("\"return_code\":0"));
    }

    @Test
    void executeWithArgs() {
        String code = """
            package test;
            public class ArgsTest {
                public static void main(String[] args) {
                    for (String arg : args) {
                        System.out.println("Arg: " + arg);
                    }
                }
            }
            """;

        ToolUse use = new ToolUse("test-2", "code_execution", Map.of(
            "code", code,
            "class_name", "test.ArgsTest",
            "args", List.of("foo", "bar", "baz")
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Arg: foo"));
        assertTrue(result.content().contains("Arg: bar"));
        assertTrue(result.content().contains("Arg: baz"));
    }

    @Test
    void executeCustomMethod() {
        String code = """
            package test;
            public class CustomMethod {
                public static void main(String[] args) {
                    System.out.println("main called");
                }

                public static void customRun() {
                    System.out.println("customRun called");
                }
            }
            """;

        ToolUse use = new ToolUse("test-3", "code_execution", Map.of(
            "code", code,
            "class_name", "test.CustomMethod",
            "method", "customRun"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("customRun called"));
        assertFalse(result.content().contains("main called"));
    }

    @Test
    void executeInstanceMethod() {
        String code = """
            package test;
            public class InstanceMethod {
                private String message = "Instance message";

                public void printMessage() {
                    System.out.println(message);
                }
            }
            """;

        ToolUse use = new ToolUse("test-4", "code_execution", Map.of(
            "code", code,
            "class_name", "test.InstanceMethod",
            "method", "printMessage"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Instance message"));
    }

    // === Output Capture Tests ===

    @Test
    void captureStdout() {
        String code = """
            package test;
            public class StdoutTest {
                public static void main(String[] args) {
                    System.out.println("Line 1");
                    System.out.println("Line 2");
                    System.out.println("Line 3");
                }
            }
            """;

        ToolUse use = new ToolUse("test-5", "code_execution", Map.of(
            "code", code,
            "class_name", "test.StdoutTest"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Line 1"));
        assertTrue(result.content().contains("Line 2"));
        assertTrue(result.content().contains("Line 3"));
    }

    @Test
    void captureStderr() {
        String code = """
            package test;
            public class StderrTest {
                public static void main(String[] args) {
                    System.err.println("Error message");
                    System.out.println("Normal output");
                }
            }
            """;

        ToolUse use = new ToolUse("test-6", "code_execution", Map.of(
            "code", code,
            "class_name", "test.StderrTest"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Error message"));
        assertTrue(result.content().contains("Normal output"));
        assertTrue(result.content().contains("\"stderr\""));
    }

    @Test
    void captureMixedOutput() {
        String code = """
            package test;
            public class MixedOutput {
                public static void main(String[] args) {
                    System.out.println("stdout 1");
                    System.err.println("stderr 1");
                    System.out.println("stdout 2");
                    System.err.println("stderr 2");
                }
            }
            """;

        ToolUse use = new ToolUse("test-7", "code_execution", Map.of(
            "code", code,
            "class_name", "test.MixedOutput"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("stdout 1"));
        assertTrue(result.content().contains("stdout 2"));
        assertTrue(result.content().contains("stderr 1"));
        assertTrue(result.content().contains("stderr 2"));
    }

    // === Compilation Error Tests ===

    @Test
    void compilationError() {
        String code = """
            package test;
            public class SyntaxError {
                public static void main(String[] args) {
                    // Missing semicolon
                    int x = 5
                }
            }
            """;

        ToolUse use = new ToolUse("test-8", "code_execution", Map.of(
            "code", code,
            "class_name", "test.SyntaxError"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError()); // Tool succeeds, reports compilation error in output
        assertTrue(result.content().contains("Compilation failed"));
        assertTrue(result.content().contains("\"return_code\":1"));
    }

    @Test
    void compilationErrorMissingClass() {
        String code = """
            package test;
            public class MissingDep {
                public static void main(String[] args) {
                    NonExistentClass x = new NonExistentClass();
                }
            }
            """;

        ToolUse use = new ToolUse("test-9", "code_execution", Map.of(
            "code", code,
            "class_name", "test.MissingDep"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Compilation failed"));
        assertTrue(result.content().contains("NonExistentClass"));
    }

    // === Runtime Exception Tests ===

    @Test
    void runtimeException() {
        String code = """
            package test;
            public class RuntimeError {
                public static void main(String[] args) {
                    throw new RuntimeException("Test exception");
                }
            }
            """;

        ToolUse use = new ToolUse("test-10", "code_execution", Map.of(
            "code", code,
            "class_name", "test.RuntimeError"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("RuntimeException"));
        assertTrue(result.content().contains("Test exception"));
        assertTrue(result.content().contains("\"return_code\":1"));
    }

    @Test
    void nullPointerException() {
        String code = """
            package test;
            public class NullPointer {
                public static void main(String[] args) {
                    String s = null;
                    System.out.println(s.length());
                }
            }
            """;

        ToolUse use = new ToolUse("test-11", "code_execution", Map.of(
            "code", code,
            "class_name", "test.NullPointer"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("NullPointerException"));
        assertTrue(result.content().contains("\"return_code\":1"));
    }

    @Test
    void arrayIndexOutOfBounds() {
        String code = """
            package test;
            public class ArrayBounds {
                public static void main(String[] args) {
                    int[] arr = new int[5];
                    System.out.println(arr[10]);
                }
            }
            """;

        ToolUse use = new ToolUse("test-12", "code_execution", Map.of(
            "code", code,
            "class_name", "test.ArrayBounds"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("ArrayIndexOutOfBoundsException"));
        assertTrue(result.content().contains("\"return_code\":1"));
    }

    // === Class Redeployment Tests ===

    @Test
    void redeployClass() {
        String codeV1 = """
            package test;
            public class Redeployable {
                public static void main(String[] args) {
                    System.out.println("Version 1");
                }
            }
            """;

        String codeV2 = """
            package test;
            public class Redeployable {
                public static void main(String[] args) {
                    System.out.println("Version 2");
                }
            }
            """;

        // First deployment
        ToolUse use1 = new ToolUse("test-13a", "code_execution", Map.of(
            "code", codeV1,
            "class_name", "test.Redeployable"
        ));
        ToolResult result1 = codeExecutionTool.execute(use1);
        assertFalse(result1.isError());
        assertTrue(result1.content().contains("Version 1"));

        // Redeployment
        ToolUse use2 = new ToolUse("test-13b", "code_execution", Map.of(
            "code", codeV2,
            "class_name", "test.Redeployable"
        ));
        ToolResult result2 = codeExecutionTool.execute(use2);
        assertFalse(result2.isError());
        assertTrue(result2.content().contains("Version 2"));
    }

    // === Complex Code Tests ===

    @Test
    void executeWithInnerClass() {
        String code = """
            package test;
            public class WithInner {
                public static void main(String[] args) {
                    Inner inner = new Inner();
                    inner.greet();
                }

                static class Inner {
                    void greet() {
                        System.out.println("Hello from inner class");
                    }
                }
            }
            """;

        ToolUse use = new ToolUse("test-14", "code_execution", Map.of(
            "code", code,
            "class_name", "test.WithInner"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Hello from inner class"));
    }

    @Test
    void executeWithLambda() {
        String code = """
            package test;
            import java.util.Arrays;
            import java.util.List;

            public class WithLambda {
                public static void main(String[] args) {
                    List<String> items = Arrays.asList("apple", "banana", "cherry");
                    items.forEach(item -> System.out.println("Item: " + item));
                }
            }
            """;

        ToolUse use = new ToolUse("test-15", "code_execution", Map.of(
            "code", code,
            "class_name", "test.WithLambda"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Item: apple"));
        assertTrue(result.content().contains("Item: banana"));
        assertTrue(result.content().contains("Item: cherry"));
    }

    @Test
    void executeWithStreams() {
        String code = """
            package test;
            import java.util.stream.IntStream;

            public class WithStreams {
                public static void main(String[] args) {
                    int sum = IntStream.rangeClosed(1, 10).sum();
                    System.out.println("Sum: " + sum);
                }
            }
            """;

        ToolUse use = new ToolUse("test-16", "code_execution", Map.of(
            "code", code,
            "class_name", "test.WithStreams"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Sum: 55"));
    }

    @Test
    void executeWithRecords() {
        String code = """
            package test;

            public class WithRecords {
                record Person(String name, int age) {}

                public static void main(String[] args) {
                    Person p = new Person("Alice", 30);
                    System.out.println("Name: " + p.name());
                    System.out.println("Age: " + p.age());
                }
            }
            """;

        ToolUse use = new ToolUse("test-17", "code_execution", Map.of(
            "code", code,
            "class_name", "test.WithRecords"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("Name: Alice"));
        assertTrue(result.content().contains("Age: 30"));
    }

    // === Error Cases ===

    @Test
    void missingCode() {
        ToolUse use = new ToolUse("test-18", "code_execution", Map.of(
            "class_name", "test.NoCode"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("code is required"));
    }

    @Test
    void missingClassName() {
        ToolUse use = new ToolUse("test-19", "code_execution", Map.of(
            "code", "public class Test {}"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertTrue(result.isError());
        assertTrue(result.content().contains("class_name is required"));
    }

    @Test
    void methodNotFound() {
        String code = """
            package test;
            public class NoMethod {
                public static void main(String[] args) {
                    System.out.println("main");
                }
            }
            """;

        ToolUse use = new ToolUse("test-20", "code_execution", Map.of(
            "code", code,
            "class_name", "test.NoMethod",
            "method", "nonExistentMethod"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError()); // Tool succeeds, reports error in output
        assertTrue(result.content().contains("Method not found"));
    }

    // === Special Characters and Unicode Tests ===

    @Test
    void executeWithUnicode() {
        String code = """
            package test;
            public class UnicodeTest {
                public static void main(String[] args) {
                    System.out.println("Hello, 世界! 🌍");
                }
            }
            """;

        ToolUse use = new ToolUse("test-21", "code_execution", Map.of(
            "code", code,
            "class_name", "test.UnicodeTest"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        assertTrue(result.content().contains("世界"));
    }

    @Test
    void executeWithSpecialCharacters() {
        String code = """
            package test;
            public class SpecialChars {
                public static void main(String[] args) {
                    System.out.println("Quote: \\"Hello\\"");
                    System.out.println("Tab:\\tafter tab");
                    System.out.println("Backslash: \\\\");
                }
            }
            """;

        ToolUse use = new ToolUse("test-22", "code_execution", Map.of(
            "code", code,
            "class_name", "test.SpecialChars"
        ));
        ToolResult result = codeExecutionTool.execute(use);

        assertFalse(result.isError());
        // Output should be properly escaped in JSON
        assertTrue(result.content().contains("stdout"));
    }
}
