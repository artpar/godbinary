package com.god.integration;

import com.god.core.CompileResult;
import com.god.core.Compiler;
import com.god.core.DeployResult;
import com.god.core.Deployer;
import com.god.introspect.Introspector;
import com.god.llm.message.ContentBlock;
import com.god.llm.message.Message;
import com.god.llm.message.Role;
import com.god.session.ClassState;
import com.god.session.SQLiteSessionStore;
import org.junit.jupiter.api.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for multi-generation workflows - simulating multiple CLI invocations
 * where each "turn" builds on previous work.
 *
 * This tests the core GOD Binary use case: iterative self-modification across sessions.
 */
@DisplayName("Multi-Generation Workflow Tests")
class GenerationsTest {

    private Path tempDir;
    private Compiler compiler;
    private Deployer deployer;
    private Introspector introspector;

    @BeforeEach
    void setUp() throws Exception {
        tempDir = Files.createTempDirectory("god-gen-test");
        System.setProperty("god.data.dir", tempDir.toString());

        compiler = Compiler.createWithTempDir();
        deployer = new Deployer(compiler);
        introspector = new Introspector();
        introspector.setClassLoader(deployer.getClassLoader());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (tempDir != null) {
            Files.walk(tempDir)
                .sorted((a, b) -> -a.compareTo(b))
                .forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                });
        }
    }

    @Test
    @DisplayName("Generation 1→2: Create class, persist, restore, and extend")
    void twoGenerationWorkflow() throws Exception {
        String sessionName = "gen-workflow";

        // === GENERATION 1: Create and persist a class ===
        String sourceV1 = """
            package gen.test;
            public class Counter {
                private int count = 0;
                public int increment() { return ++count; }
                public int getCount() { return count; }
            }
            """;

        try (SQLiteSessionStore session1 = SQLiteSessionStore.create(sessionName, tempDir)) {
            // Compile
            CompileResult r1 = compiler.compile("gen.test.Counter", sourceV1);
            assertTrue(r1.success());

            // Persist compiled class to session
            session1.saveClass("gen.test.Counter", "compiled", sourceV1, r1.bytecode());

            // Log what happened
            session1.appendMessage(Message.user("Create a Counter class"));
            session1.appendMessage(new Message(Role.ASSISTANT, List.of(
                new ContentBlock.Text("Created gen.test.Counter with increment() and getCount()")
            )));
        }

        // === GENERATION 2: Restore and extend ===
        try (SQLiteSessionStore session2 = SQLiteSessionStore.open(sessionName, tempDir)) {
            // Verify conversation history is available
            List<Message> history = session2.loadMessages();
            assertEquals(2, history.size(), "Should have 2 messages from gen 1");

            // Verify class state was persisted
            List<ClassState> classes = session2.loadClasses();
            assertEquals(1, classes.size());
            assertEquals("gen.test.Counter", classes.get(0).className());

            // Restore the class by deploying persisted bytecode
            DeployResult restored = deployer.defineClass("gen.test.Counter", classes.get(0).bytecode());
            assertTrue(restored.success(), "Should restore class from persisted bytecode");
            introspector.registerDeployedClass(restored.loadedClass());

            // Use the restored class
            introspector.registerPackage("gen.test");
            String id = introspector.createInstance("gen.test.Counter", List.of());

            Object count1 = introspector.invokeMethod(id, "increment", List.of());
            assertEquals(1, count1);

            Object count2 = introspector.invokeMethod(id, "increment", List.of());
            assertEquals(2, count2);

            // Log generation 2 work
            session2.appendMessage(Message.user("Use the Counter class"));
            session2.appendMessage(new Message(Role.ASSISTANT, List.of(
                new ContentBlock.Text("Restored Counter from session, incremented to 2")
            )));
        }

        // === VERIFY: Both generations are in history ===
        try (SQLiteSessionStore session3 = SQLiteSessionStore.open(sessionName, tempDir)) {
            List<Message> fullHistory = session3.loadMessages();
            assertEquals(4, fullHistory.size(), "Should have 4 messages total");
        }
    }

    @Test
    @DisplayName("Evolution: Class modified across 3 generations")
    void threeGenerationEvolution() throws Exception {
        String sessionName = "evolution";

        // === GEN 1: Create simple class ===
        String sourceV1 = """
            package evolve;
            public class Evolver {
                public String getGeneration() { return "gen1"; }
            }
            """;

        byte[] bytecodeV1;
        try (SQLiteSessionStore session = SQLiteSessionStore.create(sessionName, tempDir)) {
            CompileResult r = compiler.compile("evolve.Evolver", sourceV1);
            assertTrue(r.success());
            bytecodeV1 = r.bytecode();
            session.saveClass("evolve.Evolver", "compiled", sourceV1, bytecodeV1);
            session.appendMessage(Message.user("Gen 1: Create Evolver"));
        }

        // === GEN 2: Modify the class (body change only, allowed by JVM) ===
        String sourceV2 = """
            package evolve;
            public class Evolver {
                public String getGeneration() { return "gen2-modified"; }
            }
            """;

        // Note: We need a fresh compiler to avoid conflicts with the temp directory
        Compiler compiler2 = Compiler.createWithTempDir();
        Deployer deployer2 = new Deployer(compiler2);

        byte[] bytecodeV2;
        try (SQLiteSessionStore session = SQLiteSessionStore.open(sessionName, tempDir)) {
            // First, restore V1
            List<ClassState> classes = session.loadClasses();
            DeployResult d1 = deployer2.defineClass("evolve.Evolver", classes.get(0).bytecode());
            assertTrue(d1.success());

            // Compile V2
            CompileResult r2 = compiler2.compile("evolve.Evolver", sourceV2);
            assertTrue(r2.success());
            bytecodeV2 = r2.bytecode();

            // Redefine (hot swap)
            DeployResult d2 = deployer2.redefineClass("evolve.Evolver", bytecodeV2);
            assertTrue(d2.success(), "Should hot-swap to gen2: " + d2.error());

            // Verify new behavior
            Introspector intro2 = new Introspector();
            intro2.setClassLoader(deployer2.getClassLoader());
            intro2.registerDeployedClass(d1.loadedClass());
            intro2.registerPackage("evolve");

            String id = intro2.createInstance("evolve.Evolver", List.of());
            Object gen = intro2.invokeMethod(id, "getGeneration", List.of());
            assertEquals("gen2-modified", gen, "Should return gen2 after hot-swap");

            // Persist V2
            session.saveClass("evolve.Evolver", "recompiled-gen2", sourceV2, bytecodeV2);
            session.appendMessage(Message.user("Gen 2: Modify Evolver"));
        }

        // === GEN 3: Verify latest version is persisted ===
        Compiler compiler3 = Compiler.createWithTempDir();
        Deployer deployer3 = new Deployer(compiler3);

        try (SQLiteSessionStore session = SQLiteSessionStore.open(sessionName, tempDir)) {
            List<ClassState> classes = session.loadClasses();
            assertEquals(1, classes.size());

            ClassState latest = classes.get(0);
            assertEquals("recompiled-gen2", latest.origin(), "Should have gen2 origin");
            assertTrue(latest.sourceText().contains("gen2-modified"), "Should have gen2 source");

            // Deploy and verify
            DeployResult d = deployer3.defineClass("evolve.Evolver", latest.bytecode());
            assertTrue(d.success());

            Introspector intro3 = new Introspector();
            intro3.setClassLoader(deployer3.getClassLoader());
            intro3.registerDeployedClass(d.loadedClass());
            intro3.registerPackage("evolve");

            String id = intro3.createInstance("evolve.Evolver", List.of());
            Object gen = intro3.invokeMethod(id, "getGeneration", List.of());
            assertEquals("gen2-modified", gen, "Gen3 should see gen2 code");

            // Verify full history
            List<Message> history = session.loadMessages();
            assertEquals(2, history.size());
        }
    }

    @Test
    @DisplayName("Multiple classes across generations")
    void multipleClassesAcrossGenerations() throws Exception {
        String sessionName = "multi-class";

        // Gen 1: Create two related classes
        String mathSource = """
            package multi;
            public class MathHelper {
                public static int add(int a, int b) { return a + b; }
            }
            """;

        String calcSource = """
            package multi;
            public class Calculator {
                public int calculate(int x, int y) { return MathHelper.add(x, y); }
            }
            """;

        try (SQLiteSessionStore session = SQLiteSessionStore.create(sessionName, tempDir)) {
            CompileResult r1 = compiler.compile("multi.MathHelper", mathSource);
            assertTrue(r1.success());
            session.saveClass("multi.MathHelper", "compiled", mathSource, r1.bytecode());

            CompileResult r2 = compiler.compile("multi.Calculator", calcSource);
            assertTrue(r2.success());
            session.saveClass("multi.Calculator", "compiled", calcSource, r2.bytecode());
        }

        // Gen 2: Verify both classes can be restored and work together
        Compiler compiler2 = Compiler.createWithTempDir();
        Deployer deployer2 = new Deployer(compiler2);
        Introspector intro2 = new Introspector();
        intro2.setClassLoader(deployer2.getClassLoader());

        try (SQLiteSessionStore session = SQLiteSessionStore.open(sessionName, tempDir)) {
            List<ClassState> classes = session.loadClasses();
            assertEquals(2, classes.size(), "Should have 2 classes");

            // Deploy both - order matters! MathHelper first since Calculator depends on it
            for (ClassState cls : classes) {
                if (cls.className().equals("multi.MathHelper")) {
                    DeployResult d = deployer2.defineClass(cls.className(), cls.bytecode());
                    assertTrue(d.success());
                    intro2.registerDeployedClass(d.loadedClass());
                }
            }
            for (ClassState cls : classes) {
                if (cls.className().equals("multi.Calculator")) {
                    DeployResult d = deployer2.defineClass(cls.className(), cls.bytecode());
                    assertTrue(d.success());
                    intro2.registerDeployedClass(d.loadedClass());
                }
            }

            // Use Calculator which depends on MathHelper
            intro2.registerPackage("multi");
            String id = intro2.createInstance("multi.Calculator", List.of());
            Object result = intro2.invokeMethod(id, "calculate", List.of(10, 20));
            assertEquals(30, result, "Calculator should use MathHelper.add");
        }
    }

    @Test
    @DisplayName("Conversation context grows across generations")
    void conversationContextGrows() throws Exception {
        String sessionName = "context-growth";

        // Simulate 5 turns
        for (int turn = 1; turn <= 5; turn++) {
            if (turn == 1) {
                try (SQLiteSessionStore session = SQLiteSessionStore.create(sessionName, tempDir)) {
                    session.appendMessage(Message.user("Turn " + turn + " user message"));
                    session.appendMessage(new Message(Role.ASSISTANT, List.of(
                        new ContentBlock.Text("Turn " + turn + " response")
                    )));
                    session.recordUsage(100 * turn, 50 * turn);
                }
            } else {
                try (SQLiteSessionStore session = SQLiteSessionStore.open(sessionName, tempDir)) {
                    // Verify growing history
                    List<Message> history = session.loadMessages();
                    assertEquals((turn - 1) * 2, history.size(),
                        "Should have " + ((turn - 1) * 2) + " messages before turn " + turn);

                    // Add this turn's messages
                    session.appendMessage(Message.user("Turn " + turn + " user message"));
                    session.appendMessage(new Message(Role.ASSISTANT, List.of(
                        new ContentBlock.Text("Turn " + turn + " response")
                    )));
                    session.recordUsage(100 * turn, 50 * turn);
                }
            }
        }

        // Verify final state
        try (SQLiteSessionStore session = SQLiteSessionStore.open(sessionName, tempDir)) {
            List<Message> history = session.loadMessages();
            assertEquals(10, history.size(), "Should have 10 messages after 5 turns");

            var usage = session.getTotalUsage();
            assertEquals(1500, usage.totalInputTokens(), "Should have accumulated 100+200+300+400+500 input tokens");
            assertEquals(750, usage.totalOutputTokens(), "Should have accumulated 50+100+150+200+250 output tokens");
        }
    }
}
