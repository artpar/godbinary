package com.god.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Deployer Tests")
class DeployerTest {

    private Compiler compiler;
    private Deployer deployer;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        compiler = new Compiler(tempDir);
        deployer = new Deployer(compiler);
    }

    @Test
    @DisplayName("Define new class successfully")
    void defineNewClass() {
        String source = """
            package com.test.deploy;

            public class NewClass {
                public String getValue() {
                    return "hello";
                }
            }
            """;

        CompileResult compiled = compiler.compile("com.test.deploy.NewClass", source);
        DeployResult result = deployer.defineClass("com.test.deploy.NewClass", compiled.bytecode());

        assertTrue(result.success());
        assertEquals("com.test.deploy.NewClass", result.className());
        assertNotNull(result.loadedClass());
        assertEquals("com.test.deploy.NewClass", result.loadedClass().getName());
    }

    @Test
    @DisplayName("Get deployed class by name")
    void getDeployedClass() {
        String source = """
            package com.test.deploy;
            public class Retrievable {}
            """;

        CompileResult compiled = compiler.compile("com.test.deploy.Retrievable", source);
        deployer.defineClass("com.test.deploy.Retrievable", compiled.bytecode());

        Class<?> clazz = deployer.getDeployedClass("com.test.deploy.Retrievable");

        assertNotNull(clazz);
        assertEquals("com.test.deploy.Retrievable", clazz.getName());
    }

    @Test
    @DisplayName("Check if class is deployed")
    void isDeployed() {
        String source = """
            package com.test.deploy;
            public class CheckDeployed {}
            """;

        assertFalse(deployer.isDeployed("com.test.deploy.CheckDeployed"));

        CompileResult compiled = compiler.compile("com.test.deploy.CheckDeployed", source);
        deployer.defineClass("com.test.deploy.CheckDeployed", compiled.bytecode());

        assertTrue(deployer.isDeployed("com.test.deploy.CheckDeployed"));
    }

    @Test
    @DisplayName("Get deployed class count")
    void deployedCount() {
        assertEquals(0, deployer.deployedCount());

        String source1 = """
            package com.test.deploy;
            public class Count1 {}
            """;
        String source2 = """
            package com.test.deploy;
            public class Count2 {}
            """;

        CompileResult c1 = compiler.compile("com.test.deploy.Count1", source1);
        CompileResult c2 = compiler.compile("com.test.deploy.Count2", source2);

        deployer.defineClass("com.test.deploy.Count1", c1.bytecode());
        assertEquals(1, deployer.deployedCount());

        deployer.defineClass("com.test.deploy.Count2", c2.bytecode());
        assertEquals(2, deployer.deployedCount());
    }

    @Test
    @DisplayName("Get all deployed classes")
    void getDeployedClasses() {
        String source = """
            package com.test.deploy;
            public class ForMap {}
            """;

        CompileResult compiled = compiler.compile("com.test.deploy.ForMap", source);
        deployer.defineClass("com.test.deploy.ForMap", compiled.bytecode());

        var classes = deployer.getDeployedClasses();

        assertFalse(classes.isEmpty());
        assertTrue(classes.containsKey("com.test.deploy.ForMap"));
    }

    @Test
    @DisplayName("Test class in sandbox successfully")
    void testInSandboxSuccess() {
        String source = """
            package com.test.deploy;

            public class SandboxTest {
                public int compute() {
                    return 42;
                }
            }
            """;

        CompileResult compiled = compiler.compile("com.test.deploy.SandboxTest", source);
        SandboxResult result = deployer.testInSandbox("com.test.deploy.SandboxTest", compiled.bytecode());

        assertTrue(result.success());
        assertEquals("com.test.deploy.SandboxTest", result.className());
        assertNotNull(result.loadedClass());
        assertTrue(result.methodCount() > 0);
        assertTrue(result.loadTimeMs() >= 0);
        assertNull(result.error());
    }

    @Test
    @DisplayName("Sandbox test captures load time")
    void sandboxCapturesLoadTime() {
        String source = """
            package com.test.deploy;
            public class TimedLoad {}
            """;

        CompileResult compiled = compiler.compile("com.test.deploy.TimedLoad", source);
        SandboxResult result = deployer.testInSandbox("com.test.deploy.TimedLoad", compiled.bytecode());

        assertTrue(result.success());
        assertTrue(result.loadTimeMs() >= 0);
    }

    @Test
    @DisplayName("Define class with inner class")
    void defineClassWithInnerClass() {
        String source = """
            package com.test.deploy;

            public class WithInner {
                public static class Inner {
                    public String getName() {
                        return "inner";
                    }
                }

                public Inner createInner() {
                    return new Inner();
                }
            }
            """;

        CompileResult compiled = compiler.compile("com.test.deploy.WithInner", source);
        DeployResult result = deployer.defineClass("com.test.deploy.WithInner", compiled.bytecode());

        assertTrue(result.success());
        // Inner class should also be deployed
        assertTrue(deployer.isDeployed("com.test.deploy.WithInner$Inner"));
    }

    @Test
    @DisplayName("Instantiate deployed class via reflection")
    void instantiateDeployedClass() throws Exception {
        String source = """
            package com.test.deploy;

            public class Instantiable {
                private String value = "created";

                public String getValue() {
                    return value;
                }
            }
            """;

        CompileResult compiled = compiler.compile("com.test.deploy.Instantiable", source);
        DeployResult result = deployer.defineClass("com.test.deploy.Instantiable", compiled.bytecode());

        Object instance = result.loadedClass().getDeclaredConstructor().newInstance();
        var method = result.loadedClass().getMethod("getValue");
        String value = (String) method.invoke(instance);

        assertEquals("created", value);
    }

    @Test
    @DisplayName("DeployResult failure contains error message")
    void deployResultFailure() {
        // Try to define a class with invalid bytecode
        byte[] invalidBytecode = new byte[]{1, 2, 3, 4};
        DeployResult result = deployer.defineClass("com.test.Invalid", invalidBytecode);

        assertFalse(result.success());
        assertNotNull(result.error());
        assertNull(result.loadedClass());
    }

    @Test
    @DisplayName("SandboxResult failure contains error")
    void sandboxResultFailure() {
        byte[] invalidBytecode = new byte[]{1, 2, 3, 4};
        SandboxResult result = deployer.testInSandbox("com.test.Invalid", invalidBytecode);

        assertFalse(result.success());
        assertNotNull(result.error());
        assertNull(result.loadedClass());
    }

    @Test
    @DisplayName("Rollback without original bytecode returns false")
    void rollbackWithoutOriginal() {
        boolean result = deployer.rollback("com.nonexistent.Class");

        assertFalse(result);
    }
}
