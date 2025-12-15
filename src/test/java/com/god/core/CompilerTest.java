package com.god.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Compiler Tests")
class CompilerTest {

    private Compiler compiler;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        compiler = new Compiler(tempDir);
    }

    @Test
    @DisplayName("Compile simple class successfully")
    void compileSimpleClass() {
        String source = """
            package com.test;

            public class Hello {
                public String greet() {
                    return "Hello, World!";
                }
            }
            """;

        CompileResult result = compiler.compile("com.test.Hello", source);

        assertTrue(result.success());
        assertEquals("com.test.Hello", result.className());
        assertNotNull(result.bytecode());
        assertTrue(result.bytecode().length > 0);
        assertTrue(result.errors().isEmpty());
    }

    @Test
    @DisplayName("Compile class with syntax error fails")
    void compileSyntaxError() {
        String source = """
            package com.test;

            public class Broken {
                public void missing( {
                    // missing closing paren
                }
            }
            """;

        CompileResult result = compiler.compile("com.test.Broken", source);

        assertFalse(result.success());
        assertNull(result.bytecode());
        assertFalse(result.errors().isEmpty());
    }

    @Test
    @DisplayName("Compile class with undefined type fails")
    void compileUndefinedType() {
        String source = """
            package com.test;

            public class UsesUndefined {
                private UndefinedType field;
            }
            """;

        CompileResult result = compiler.compile("com.test.UsesUndefined", source);

        assertFalse(result.success());
        assertFalse(result.errors().isEmpty());
        assertTrue(result.errors().get(0).contains("UndefinedType"));
    }

    @Test
    @DisplayName("Compile class with warning produces successWithWarnings")
    void compileWithWarning() {
        String source = """
            package com.test;

            import java.util.List;
            import java.util.ArrayList;

            public class WithWarning {
                @SuppressWarnings("deprecation")
                public List rawList() {
                    return new ArrayList();
                }
            }
            """;

        CompileResult result = compiler.compile("com.test.WithWarning", source);

        // This should compile successfully
        assertTrue(result.success());
        assertNotNull(result.bytecode());
    }

    @Test
    @DisplayName("Compile class with inner class")
    void compileWithInnerClass() {
        String source = """
            package com.test;

            public class Outer {
                private class Inner {
                    public String getValue() {
                        return "inner";
                    }
                }

                public Inner createInner() {
                    return new Inner();
                }
            }
            """;

        CompileResult result = compiler.compile("com.test.Outer", source);

        assertTrue(result.success());
        assertNotNull(result.bytecode());
        // Should have created Inner class file
        assertTrue(compiler.hasClassFile("com.test.Outer$Inner"));
    }

    @Test
    @DisplayName("Get output directory")
    void getOutputDirectory() {
        assertEquals(tempDir, compiler.getOutputDir());
    }

    @Test
    @DisplayName("Get class file path")
    void getClassFilePath() {
        Path expected = tempDir.resolve("com/test/MyClass.class");
        assertEquals(expected, compiler.getClassFile("com.test.MyClass"));
    }

    @Test
    @DisplayName("Check if class file exists before compilation")
    void hasClassFileBeforeCompile() {
        assertFalse(compiler.hasClassFile("com.test.NotCompiled"));
    }

    @Test
    @DisplayName("Check if class file exists after compilation")
    void hasClassFileAfterCompile() {
        String source = """
            package com.test;
            public class Exists {}
            """;

        compiler.compile("com.test.Exists", source);

        assertTrue(compiler.hasClassFile("com.test.Exists"));
    }

    @Test
    @DisplayName("Read bytecode for compiled class")
    void readBytecode() throws Exception {
        String source = """
            package com.test;
            public class ForReading {}
            """;

        CompileResult result = compiler.compile("com.test.ForReading", source);
        byte[] readBack = compiler.readBytecode("com.test.ForReading");

        assertArrayEquals(result.bytecode(), readBack);
    }

    @Test
    @DisplayName("Find nested classes")
    void findNestedClasses() throws Exception {
        String source = """
            package com.test;

            public class Parent {
                public static class Child1 {}
                public static class Child2 {}
            }
            """;

        compiler.compile("com.test.Parent", source);
        var nested = compiler.findNestedClasses("com.test.Parent");

        assertEquals(2, nested.size());
    }

    @Test
    @DisplayName("Create compiler with temp directory")
    void createWithTempDir() {
        Compiler tempCompiler = Compiler.createWithTempDir();

        assertNotNull(tempCompiler.getOutputDir());
        assertTrue(tempCompiler.getOutputDir().toString().contains("god-compile"));
    }

    @Test
    @DisplayName("Compile multiple classes in sequence")
    void compileMultipleClasses() {
        String source1 = """
            package com.test;
            public class First {}
            """;
        String source2 = """
            package com.test;
            public class Second extends First {}
            """;

        CompileResult result1 = compiler.compile("com.test.First", source1);
        CompileResult result2 = compiler.compile("com.test.Second", source2);

        assertTrue(result1.success());
        assertTrue(result2.success());
    }
}
