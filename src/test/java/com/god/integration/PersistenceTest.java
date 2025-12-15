package com.god.integration;

import com.god.llm.message.ContentBlock;
import com.god.llm.message.Message;
import com.god.llm.message.Role;
import com.god.session.ClassState;
import com.god.session.SQLiteSessionStore;
import com.god.session.Session;
import com.god.session.TokenUsage;
import org.junit.jupiter.api.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for SQLite persistence - verifying that messages, classes, and token usage
 * survive session close/reopen (simulating multiple CLI invocations).
 */
@DisplayName("SQLite Persistence Tests")
class PersistenceTest {

    private Path tempDir;

    @BeforeEach
    void setUp() throws Exception {
        tempDir = Files.createTempDirectory("god-persist-test");
        System.setProperty("god.data.dir", tempDir.toString());
    }

    @AfterEach
    void tearDown() throws Exception {
        // Clean up temp directory
        if (tempDir != null) {
            Files.walk(tempDir)
                .sorted((a, b) -> -a.compareTo(b))
                .forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                });
        }
    }

    @Test
    @DisplayName("Messages should persist across session close/reopen")
    void messagesPersistAcrossSessions() throws Exception {
        String sessionName = "persist-messages";

        // Session 1: Write messages
        try (SQLiteSessionStore session1 = SQLiteSessionStore.create(sessionName, tempDir)) {
            Message userMsg = Message.user("Hello GOD");
            session1.appendMessage(userMsg);

            Message assistantMsg = new Message(Role.ASSISTANT, List.of(
                new ContentBlock.Text("Hello! I am GOD BINARY.")
            ));
            session1.appendMessage(assistantMsg);

            List<Message> messagesBeforeClose = session1.loadMessages();
            assertEquals(2, messagesBeforeClose.size());
        }

        // Session 2: Reopen and verify
        try (SQLiteSessionStore session2 = SQLiteSessionStore.open(sessionName, tempDir)) {
            List<Message> reloadedMessages = session2.loadMessages();

            assertEquals(2, reloadedMessages.size(), "Should have 2 messages after reopen");

            Message first = reloadedMessages.get(0);
            assertEquals(Role.USER, first.role());
            assertTrue(first.content().get(0) instanceof ContentBlock.Text);
            assertEquals("Hello GOD", ((ContentBlock.Text) first.content().get(0)).text());

            Message second = reloadedMessages.get(1);
            assertEquals(Role.ASSISTANT, second.role());
            assertEquals("Hello! I am GOD BINARY.", ((ContentBlock.Text) second.content().get(0)).text());
        }
    }

    @Test
    @DisplayName("Class state should persist across session close/reopen")
    void classStatePersistsAcrossSessions() throws Exception {
        String sessionName = "persist-classes";
        byte[] testBytecode = new byte[]{(byte)0xCA, (byte)0xFE, (byte)0xBA, (byte)0xBE, 0, 0, 0, 61}; // Java class magic + version
        String testSource = "package test; public class Foo {}";

        // Session 1: Save class
        try (SQLiteSessionStore session1 = SQLiteSessionStore.create(sessionName, tempDir)) {
            session1.saveClass("test.Foo", "compiled", testSource, testBytecode);

            List<ClassState> classesBeforeClose = session1.loadClasses();
            assertEquals(1, classesBeforeClose.size());
            assertEquals("test.Foo", classesBeforeClose.get(0).className());
        }

        // Session 2: Reopen and verify
        try (SQLiteSessionStore session2 = SQLiteSessionStore.open(sessionName, tempDir)) {
            List<ClassState> reloadedClasses = session2.loadClasses();

            assertEquals(1, reloadedClasses.size(), "Should have 1 class after reopen");

            ClassState cls = reloadedClasses.get(0);
            assertEquals("test.Foo", cls.className());
            assertEquals("compiled", cls.origin());
            assertEquals(testSource, cls.sourceText());
            assertArrayEquals(testBytecode, cls.bytecode());
        }
    }

    @Test
    @DisplayName("Token usage should accumulate across multiple turns")
    void tokenUsageAccumulatesAcrossTurns() throws Exception {
        String sessionName = "persist-tokens";

        // Turn 1: Record some usage
        try (SQLiteSessionStore session1 = SQLiteSessionStore.create(sessionName, tempDir)) {
            session1.recordUsage(100, 50);
            session1.recordUsage(200, 100);

            TokenUsage total = session1.getTotalUsage();
            assertEquals(300, total.totalInputTokens());
            assertEquals(150, total.totalOutputTokens());
        }

        // Turn 2: Add more usage
        try (SQLiteSessionStore session2 = SQLiteSessionStore.open(sessionName, tempDir)) {
            session2.recordUsage(150, 75);

            TokenUsage total = session2.getTotalUsage();
            assertEquals(450, total.totalInputTokens(), "Should accumulate input tokens");
            assertEquals(225, total.totalOutputTokens(), "Should accumulate output tokens");
        }

        // Turn 3: Verify totals persist
        try (SQLiteSessionStore session3 = SQLiteSessionStore.open(sessionName, tempDir)) {
            TokenUsage total = session3.getTotalUsage();
            assertEquals(450, total.totalInputTokens());
            assertEquals(225, total.totalOutputTokens());
        }
    }

    @Test
    @DisplayName("Multiple messages in sequence should maintain order")
    void messageOrderPreserved() throws Exception {
        String sessionName = "persist-order";

        // Create 10 messages across 2 sessions
        try (SQLiteSessionStore session1 = SQLiteSessionStore.create(sessionName, tempDir)) {
            for (int i = 1; i <= 5; i++) {
                session1.appendMessage(Message.user("Message " + i));
            }
        }

        try (SQLiteSessionStore session2 = SQLiteSessionStore.open(sessionName, tempDir)) {
            for (int i = 6; i <= 10; i++) {
                session2.appendMessage(Message.user("Message " + i));
            }
        }

        // Verify order
        try (SQLiteSessionStore session3 = SQLiteSessionStore.open(sessionName, tempDir)) {
            List<Message> messages = session3.loadMessages();
            assertEquals(10, messages.size());

            for (int i = 0; i < 10; i++) {
                String expected = "Message " + (i + 1);
                String actual = ((ContentBlock.Text) messages.get(i).content().get(0)).text();
                assertEquals(expected, actual, "Message " + (i + 1) + " should be in position " + i);
            }
        }
    }

    @Test
    @DisplayName("Tool use and tool result blocks should persist")
    void toolBlocksPersist() throws Exception {
        String sessionName = "persist-tools";

        // Create message with tool use
        try (SQLiteSessionStore session1 = SQLiteSessionStore.create(sessionName, tempDir)) {
            // Assistant message with tool use
            Message assistantMsg = new Message(Role.ASSISTANT, List.of(
                new ContentBlock.Text("Let me search for packages..."),
                new ContentBlock.ToolUse("tool_123", "search_packages", java.util.Map.of("pattern", "com.god.**"))
            ));
            session1.appendMessage(assistantMsg);

            // User message with tool result
            Message userMsg = new Message(Role.USER, List.of(
                new ContentBlock.ToolResult("tool_123", "[\"com.god.core\", \"com.god.introspect\"]", false)
            ));
            session1.appendMessage(userMsg);
        }

        // Verify tool blocks persist
        try (SQLiteSessionStore session2 = SQLiteSessionStore.open(sessionName, tempDir)) {
            List<Message> messages = session2.loadMessages();
            assertEquals(2, messages.size());

            // Check tool use block
            Message assistant = messages.get(0);
            assertEquals(2, assistant.content().size());
            assertTrue(assistant.content().get(0) instanceof ContentBlock.Text);
            assertTrue(assistant.content().get(1) instanceof ContentBlock.ToolUse);

            ContentBlock.ToolUse toolUse = (ContentBlock.ToolUse) assistant.content().get(1);
            assertEquals("tool_123", toolUse.id());
            assertEquals("search_packages", toolUse.name());
            assertEquals("com.god.**", toolUse.input().get("pattern"));

            // Check tool result block
            Message user = messages.get(1);
            assertTrue(user.content().get(0) instanceof ContentBlock.ToolResult);

            ContentBlock.ToolResult toolResult = (ContentBlock.ToolResult) user.content().get(0);
            assertEquals("tool_123", toolResult.toolUseId());
            assertTrue(toolResult.content().contains("com.god.core"));
        }
    }

    @Test
    @DisplayName("Session metadata should persist")
    void sessionMetadataPersists() throws Exception {
        String sessionName = "persist-metadata";

        // Create session and update metadata
        try (SQLiteSessionStore session1 = SQLiteSessionStore.create(sessionName, tempDir)) {
            session1.updateSession("Custom system prompt", "claude-opus-4");

            Session info = session1.getSession();
            assertEquals("Custom system prompt", info.systemPrompt());
            assertEquals("claude-opus-4", info.model());
        }

        // Verify metadata persists
        try (SQLiteSessionStore session2 = SQLiteSessionStore.open(sessionName, tempDir)) {
            Session info = session2.getSession();
            assertEquals(sessionName, info.name());
            assertEquals("Custom system prompt", info.systemPrompt());
            assertEquals("claude-opus-4", info.model());
        }
    }

    @Test
    @DisplayName("Class state update should replace previous version")
    void classStateUpdatesReplacePrevious() throws Exception {
        String sessionName = "persist-class-update";

        // Version 1
        try (SQLiteSessionStore session1 = SQLiteSessionStore.create(sessionName, tempDir)) {
            session1.saveClass("test.Updatable", "compiled", "v1 source", new byte[]{1, 2, 3});

            List<ClassState> classes = session1.loadClasses();
            assertEquals(1, classes.size());
            assertEquals("v1 source", classes.get(0).sourceText());
        }

        // Version 2 - should replace
        try (SQLiteSessionStore session2 = SQLiteSessionStore.open(sessionName, tempDir)) {
            session2.saveClass("test.Updatable", "recompiled", "v2 source", new byte[]{4, 5, 6});

            List<ClassState> classes = session2.loadClasses();
            assertEquals(1, classes.size(), "Should still have 1 class, not 2");
            assertEquals("v2 source", classes.get(0).sourceText());
            assertEquals("recompiled", classes.get(0).origin());
            assertArrayEquals(new byte[]{4, 5, 6}, classes.get(0).bytecode());
        }
    }

    @Test
    @DisplayName("Delete class should remove from persistence")
    void deleteClassRemovesFromPersistence() throws Exception {
        String sessionName = "persist-class-delete";

        // Create and delete
        try (SQLiteSessionStore session1 = SQLiteSessionStore.create(sessionName, tempDir)) {
            session1.saveClass("test.ToDelete", "compiled", "source", new byte[]{1});
            session1.saveClass("test.ToKeep", "compiled", "source", new byte[]{2});

            assertEquals(2, session1.loadClasses().size());

            session1.deleteClass("test.ToDelete");

            assertEquals(1, session1.loadClasses().size());
        }

        // Verify deletion persists
        try (SQLiteSessionStore session2 = SQLiteSessionStore.open(sessionName, tempDir)) {
            List<ClassState> classes = session2.loadClasses();
            assertEquals(1, classes.size());
            assertEquals("test.ToKeep", classes.get(0).className());
        }
    }

    @Test
    @DisplayName("Session folder structure should contain class and source files")
    void sessionFolderStructureWithFiles() throws Exception {
        String sessionName = "persist-folder-structure";
        String sourceCode = """
            package com.example;
            public class MyClass {
                public int getValue() { return 42; }
            }
            """;
        byte[] bytecode = new byte[]{(byte)0xCA, (byte)0xFE, (byte)0xBA, (byte)0xBE, 0, 0, 0, 61, 1, 2, 3, 4};

        try (SQLiteSessionStore session = SQLiteSessionStore.create(sessionName, tempDir)) {
            session.saveClass("com.example.MyClass", "compiled", sourceCode, bytecode);

            // Verify folder structure
            Path sessionDir = session.getSessionDir();
            assertTrue(Files.exists(sessionDir), "Session dir should exist");
            assertTrue(Files.exists(sessionDir.resolve("session.db")), "SQLite DB should exist");
            assertTrue(Files.isDirectory(sessionDir.resolve("classes")), "classes dir should exist");
            assertTrue(Files.isDirectory(sessionDir.resolve("sources")), "sources dir should exist");

            // Verify .class file was written
            Path classFile = session.getClassesDir().resolve("com/example/MyClass.class");
            assertTrue(Files.exists(classFile), ".class file should exist at " + classFile);
            assertArrayEquals(bytecode, Files.readAllBytes(classFile), "Bytecode should match");

            // Verify .java source file was written
            Path sourceFile = session.getSourcesDir().resolve("com/example/MyClass.java");
            assertTrue(Files.exists(sourceFile), ".java file should exist at " + sourceFile);
            assertEquals(sourceCode, Files.readString(sourceFile), "Source should match");
        }
    }

    @Test
    @DisplayName("Delete class should remove files from disk")
    void deleteClassRemovesFilesFromDisk() throws Exception {
        String sessionName = "persist-file-delete";
        String sourceCode = "package foo; public class Bar {}";
        byte[] bytecode = new byte[]{1, 2, 3, 4, 5};

        try (SQLiteSessionStore session = SQLiteSessionStore.create(sessionName, tempDir)) {
            session.saveClass("foo.Bar", "compiled", sourceCode, bytecode);

            Path classFile = session.getClassesDir().resolve("foo/Bar.class");
            Path sourceFile = session.getSourcesDir().resolve("foo/Bar.java");

            assertTrue(Files.exists(classFile), ".class file should exist");
            assertTrue(Files.exists(sourceFile), ".java file should exist");

            // Delete the class
            session.deleteClass("foo.Bar");

            assertFalse(Files.exists(classFile), ".class file should be deleted");
            assertFalse(Files.exists(sourceFile), ".java file should be deleted");
        }
    }
}
