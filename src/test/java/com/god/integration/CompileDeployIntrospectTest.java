package com.god.integration;

import com.god.core.CompileResult;
import com.god.core.Compiler;
import com.god.core.DeployResult;
import com.god.core.Deployer;
import com.god.introspect.ClassInfo;
import com.god.introspect.Introspector;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for the compile → deploy → introspect → invoke cycle.
 *
 * These tests verify that dynamically compiled and deployed classes
 * are visible to the Introspector and can be instantiated and invoked.
 *
 * THIS IS THE CORE FEATURE OF GOD BINARY.
 * If these tests fail, self-modification is broken.
 */
@DisplayName("Compile → Deploy → Introspect Integration")
class CompileDeployIntrospectTest {

    private Compiler compiler;
    private Deployer deployer;
    private Introspector introspector;

    @BeforeEach
    void setUp() {
        compiler = Compiler.createWithTempDir();
        deployer = new Deployer(compiler);
        introspector = new Introspector();

        // CRITICAL: Share the classloader so Introspector can see deployed classes
        introspector.setClassLoader(deployer.getClassLoader());
    }

    @AfterEach
    void tearDown() {
        // Compiler uses temp directory, cleaned up by JVM
    }

    @Test
    @DisplayName("Deployed class should be introspectable via get_class_info")
    void deployedClassIsIntrospectable() {
        // Compile
        String source = """
            package test.dynamic;

            public class Greeter {
                public String greet(String name) {
                    return "Hello, " + name + "!";
                }
            }
            """;

        CompileResult compiled = compiler.compile("test.dynamic.Greeter", source);
        assertTrue(compiled.success(), "Compilation should succeed: " + compiled.errors());

        // Deploy
        DeployResult deployed = deployer.defineClass("test.dynamic.Greeter", compiled.bytecode());
        assertTrue(deployed.success(), "Deployment should succeed: " + deployed.error());

        // Introspect - THIS IS THE CRITICAL TEST
        introspector.registerPackage("test.dynamic");
        ClassInfo info = introspector.getClassInfo("test.dynamic.Greeter");

        assertNotNull(info, "ClassInfo should not be null for deployed class");
        assertEquals("Greeter", info.name());
        assertEquals("test.dynamic.Greeter", info.fullName());
        assertFalse(info.isInterface());
        assertFalse(info.isAbstract());
    }

    @Test
    @DisplayName("Deployed class should be instantiable via create_instance")
    void deployedClassCanBeInstantiated() {
        // Compile and deploy
        String source = """
            package test.dynamic;

            public class Counter {
                private int count = 0;

                public int increment() {
                    return ++count;
                }

                public int getCount() {
                    return count;
                }
            }
            """;

        CompileResult compiled = compiler.compile("test.dynamic.Counter", source);
        assertTrue(compiled.success());

        DeployResult deployed = deployer.defineClass("test.dynamic.Counter", compiled.bytecode());
        assertTrue(deployed.success());

        // Register and create instance
        introspector.registerPackage("test.dynamic");
        String instanceId = introspector.createInstance("test.dynamic.Counter", List.of());

        assertNotNull(instanceId, "Instance ID should not be null");
        assertTrue(instanceId.startsWith("inst_"), "Instance ID should have correct format");
    }

    @Test
    @DisplayName("Deployed class methods should be invokable via invoke_method")
    void deployedClassMethodsCanBeInvoked() {
        // Compile and deploy
        String source = """
            package test.dynamic;

            public class Calculator {
                public int add(int a, int b) {
                    return a + b;
                }

                public String concat(String a, String b) {
                    return a + b;
                }
            }
            """;

        CompileResult compiled = compiler.compile("test.dynamic.Calculator", source);
        assertTrue(compiled.success());

        DeployResult deployed = deployer.defineClass("test.dynamic.Calculator", compiled.bytecode());
        assertTrue(deployed.success());

        // Register, create, and invoke
        introspector.registerPackage("test.dynamic");
        String instanceId = introspector.createInstance("test.dynamic.Calculator", List.of());

        // Test method invocation
        Object result = introspector.invokeMethod(instanceId, "add", List.of(2, 3));
        assertEquals(5, result);

        Object strResult = introspector.invokeMethod(instanceId, "concat", List.of("Hello, ", "World!"));
        assertEquals("Hello, World!", strResult);
    }

    @Test
    @DisplayName("Deployed class should appear in package listing")
    void deployedClassAppearsInPackageListing() {
        // Compile and deploy
        String source = """
            package test.listing;

            public class Widget {
                public void doSomething() {}
            }
            """;

        CompileResult compiled = compiler.compile("test.listing.Widget", source);
        assertTrue(compiled.success());

        DeployResult deployed = deployer.defineClass("test.listing.Widget", compiled.bytecode());
        assertTrue(deployed.success());

        // Register deployed class with introspector so it appears in listings
        introspector.registerDeployedClass(deployed.loadedClass());

        // Register package and list classes
        introspector.registerPackage("test.listing");
        List<ClassInfo> classes = introspector.listClasses("test.listing");

        assertFalse(classes.isEmpty(), "Package should contain at least one class");
        assertTrue(
            classes.stream().anyMatch(c -> c.name().equals("Widget")),
            "Widget class should appear in listing"
        );
    }

    @Test
    @DisplayName("Multiple deployed classes should all be visible")
    void multipleDeployedClassesVisible() throws IOException {
        // Deploy multiple classes
        String source1 = """
            package test.multi;
            public class Alpha { public String getName() { return "Alpha"; } }
            """;
        String source2 = """
            package test.multi;
            public class Beta { public String getName() { return "Beta"; } }
            """;
        String source3 = """
            package test.multi;
            public class Gamma { public String getName() { return "Gamma"; } }
            """;

        compiler.compile("test.multi.Alpha", source1);
        compiler.compile("test.multi.Beta", source2);
        compiler.compile("test.multi.Gamma", source3);

        DeployResult alphaResult = deployer.defineClass("test.multi.Alpha", compiler.readBytecode("test.multi.Alpha"));
        DeployResult betaResult = deployer.defineClass("test.multi.Beta", compiler.readBytecode("test.multi.Beta"));
        DeployResult gammaResult = deployer.defineClass("test.multi.Gamma", compiler.readBytecode("test.multi.Gamma"));

        // Register deployed classes with introspector
        introspector.registerDeployedClass(alphaResult.loadedClass());
        introspector.registerDeployedClass(betaResult.loadedClass());
        introspector.registerDeployedClass(gammaResult.loadedClass());

        // All should be introspectable
        introspector.registerPackage("test.multi");

        assertNotNull(introspector.getClassInfo("test.multi.Alpha"));
        assertNotNull(introspector.getClassInfo("test.multi.Beta"));
        assertNotNull(introspector.getClassInfo("test.multi.Gamma"));

        // All should be instantiable and invokable
        String alphaId = introspector.createInstance("test.multi.Alpha", List.of());
        String betaId = introspector.createInstance("test.multi.Beta", List.of());
        String gammaId = introspector.createInstance("test.multi.Gamma", List.of());

        assertEquals("Alpha", introspector.invokeMethod(alphaId, "getName", List.of()));
        assertEquals("Beta", introspector.invokeMethod(betaId, "getName", List.of()));
        assertEquals("Gamma", introspector.invokeMethod(gammaId, "getName", List.of()));
    }

    @Test
    @DisplayName("Full self-modification cycle should work end-to-end")
    void fullSelfModificationCycle() {
        // This is the exact sequence the agent performs

        // 1. Compile code
        String source = """
            package test.selfmod;

            public class DynamicTool {
                private final String prefix;

                public DynamicTool() {
                    this.prefix = "GOD says: ";
                }

                public DynamicTool(String prefix) {
                    this.prefix = prefix;
                }

                public String process(String input) {
                    return prefix + input.toUpperCase();
                }

                public static String version() {
                    return "1.0.0";
                }
            }
            """;

        CompileResult compiled = compiler.compile("test.selfmod.DynamicTool", source);
        assertTrue(compiled.success(), "Step 1: Compilation failed - " + compiled.errors());

        // 2. Deploy class
        DeployResult deployed = deployer.defineClass("test.selfmod.DynamicTool", compiled.bytecode());
        assertTrue(deployed.success(), "Step 2: Deployment failed - " + deployed.error());

        // 2b. Register deployed class with introspector
        introspector.registerDeployedClass(deployed.loadedClass());

        // 3. Register package
        boolean registered = introspector.registerPackage("test.selfmod");
        assertTrue(registered, "Step 3: Package registration failed");

        // 4. Get class info
        ClassInfo info = introspector.getClassInfo("test.selfmod.DynamicTool");
        assertNotNull(info, "Step 4: Class info retrieval failed");
        assertEquals("DynamicTool", info.name());
        assertEquals(2, info.constructors().size(), "Should have 2 constructors");

        // 5. Create instance (default constructor)
        String instanceId = introspector.createInstance("test.selfmod.DynamicTool", List.of());
        assertNotNull(instanceId, "Step 5: Instance creation failed");

        // 6. Invoke method
        Object result = introspector.invokeMethod(instanceId, "process", List.of("hello"));
        assertEquals("GOD says: HELLO", result, "Step 6: Method invocation failed");

        // 7. Create instance (parameterized constructor)
        String instanceId2 = introspector.createInstance("test.selfmod.DynamicTool", List.of("Custom: "));
        Object result2 = introspector.invokeMethod(instanceId2, "process", List.of("world"));
        assertEquals("Custom: WORLD", result2, "Step 7: Parameterized constructor failed");

        // 8. Invoke static method
        Object version = introspector.invokeStatic("test.selfmod.DynamicTool", "version", List.of());
        assertEquals("1.0.0", version, "Step 8: Static method invocation failed");

        // 9. Cleanup
        assertTrue(introspector.destroyInstance(instanceId), "Step 9: Instance destruction failed");
        assertTrue(introspector.destroyInstance(instanceId2));
    }
}
