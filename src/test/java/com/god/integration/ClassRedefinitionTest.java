package com.god.integration;

import com.god.core.CompileResult;
import com.god.core.Compiler;
import com.god.core.DeployResult;
import com.god.core.Deployer;
import com.god.introspect.Introspector;
import org.junit.jupiter.api.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for hot class redefinition - modifying a class while instances are live.
 */
@DisplayName("Class Redefinition Tests")
class ClassRedefinitionTest {

    private Compiler compiler;
    private Deployer deployer;
    private Introspector introspector;

    @BeforeEach
    void setUp() {
        compiler = Compiler.createWithTempDir();
        deployer = new Deployer(compiler);
        introspector = new Introspector();
        introspector.setClassLoader(deployer.getClassLoader());
    }

    @Test
    @DisplayName("Redefined class should change behavior on existing instances")
    void redefineChangesExistingInstanceBehavior() throws Exception {
        // 1. Compile and deploy v1
        String sourceV1 = """
            package test.redef;
            public class HotSwap {
                public String getVersion() { return "v1"; }
            }
            """;

        CompileResult r1 = compiler.compile("test.redef.HotSwap", sourceV1);
        assertTrue(r1.success(), "v1 compilation failed: " + r1.errors());

        DeployResult d1 = deployer.defineClass("test.redef.HotSwap", r1.bytecode());
        assertTrue(d1.success(), "v1 deployment failed: " + d1.error());
        introspector.registerDeployedClass(d1.loadedClass());

        // 2. Create instance and verify v1 behavior
        introspector.registerPackage("test.redef");
        String instanceId = introspector.createInstance("test.redef.HotSwap", List.of());

        Object resultV1 = introspector.invokeMethod(instanceId, "getVersion", List.of());
        assertEquals("v1", resultV1, "Instance should return v1 initially");

        // 3. Recompile with v2
        String sourceV2 = """
            package test.redef;
            public class HotSwap {
                public String getVersion() { return "v2 MODIFIED"; }
            }
            """;

        CompileResult r2 = compiler.compile("test.redef.HotSwap", sourceV2);
        assertTrue(r2.success(), "v2 compilation failed: " + r2.errors());

        // 4. Redefine the class (NOT define - the class already exists)
        DeployResult d2 = deployer.redefineClass("test.redef.HotSwap", r2.bytecode());
        assertTrue(d2.success(), "v2 redefinition failed: " + d2.error());

        // 5. Call same instance - should now return v2!
        Object resultV2 = introspector.invokeMethod(instanceId, "getVersion", List.of());
        assertEquals("v2 MODIFIED", resultV2, "Same instance should return v2 after redefinition");
    }

    @Test
    @DisplayName("Adding new method via redefinition should fail (JVM limitation)")
    void redefineCannotAddMethods() throws Exception {
        // 1. Deploy v1 with one method
        String sourceV1 = """
            package test.redef;
            public class AddMethod {
                public String original() { return "original"; }
            }
            """;

        CompileResult r1 = compiler.compile("test.redef.AddMethod", sourceV1);
        assertTrue(r1.success());
        DeployResult d1 = deployer.defineClass("test.redef.AddMethod", r1.bytecode());
        assertTrue(d1.success());

        // 2. Try to add a new method
        String sourceV2 = """
            package test.redef;
            public class AddMethod {
                public String original() { return "original"; }
                public String newMethod() { return "new"; }
            }
            """;

        CompileResult r2 = compiler.compile("test.redef.AddMethod", sourceV2);
        assertTrue(r2.success());

        // 3. Redefinition should fail - can't add methods!
        DeployResult d2 = deployer.redefineClass("test.redef.AddMethod", r2.bytecode());
        assertFalse(d2.success(), "Adding methods via redefinition should fail");
        assertTrue(d2.error().contains("schema") || d2.error().contains("UnsupportedOperationException"),
            "Error should mention schema change limitation: " + d2.error());
    }

    @Test
    @DisplayName("Removing method via redefinition should fail (JVM limitation)")
    void redefineCannotRemoveMethods() throws Exception {
        // 1. Deploy v1 with two methods
        String sourceV1 = """
            package test.redef;
            public class RemoveMethod {
                public String method1() { return "one"; }
                public String method2() { return "two"; }
            }
            """;

        CompileResult r1 = compiler.compile("test.redef.RemoveMethod", sourceV1);
        assertTrue(r1.success());
        DeployResult d1 = deployer.defineClass("test.redef.RemoveMethod", r1.bytecode());
        assertTrue(d1.success());

        // 2. Try to remove a method
        String sourceV2 = """
            package test.redef;
            public class RemoveMethod {
                public String method1() { return "one"; }
            }
            """;

        CompileResult r2 = compiler.compile("test.redef.RemoveMethod", sourceV2);
        assertTrue(r2.success());

        // 3. Redefinition should fail - can't remove methods!
        DeployResult d2 = deployer.redefineClass("test.redef.RemoveMethod", r2.bytecode());
        assertFalse(d2.success(), "Removing methods via redefinition should fail");
    }

    @Test
    @DisplayName("Adding new field via redefinition should fail (JVM limitation)")
    void redefineCannotAddFields() throws Exception {
        // 1. Deploy v1 with one field
        String sourceV1 = """
            package test.redef;
            public class AddField {
                public int x = 1;
                public int getX() { return x; }
            }
            """;

        CompileResult r1 = compiler.compile("test.redef.AddField", sourceV1);
        assertTrue(r1.success());
        DeployResult d1 = deployer.defineClass("test.redef.AddField", r1.bytecode());
        assertTrue(d1.success());

        // 2. Try to add a new field
        String sourceV2 = """
            package test.redef;
            public class AddField {
                public int x = 1;
                public int y = 2;
                public int getX() { return x; }
            }
            """;

        CompileResult r2 = compiler.compile("test.redef.AddField", sourceV2);
        assertTrue(r2.success());

        // 3. Redefinition should fail - can't add fields!
        DeployResult d2 = deployer.redefineClass("test.redef.AddField", r2.bytecode());
        assertFalse(d2.success(), "Adding fields via redefinition should fail");
    }
}
