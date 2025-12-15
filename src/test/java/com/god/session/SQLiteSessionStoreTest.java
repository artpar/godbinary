package com.god.session;

import com.god.llm.message.ContentBlock;
import com.god.llm.message.Message;
import com.god.llm.message.Role;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SQLiteSessionStore Tests")
class SQLiteSessionStoreTest {

    @TempDir
    Path tempDir;

    private Path originalDir;

    @BeforeEach
    void setUp() {
        originalDir = SQLiteSessionStore.getSessionsDir();
        SQLiteSessionStore.setSessionsDir(tempDir);
    }

    @AfterEach
    void tearDown() {
        SQLiteSessionStore.setSessionsDir(originalDir);
    }

    @Test
    @DisplayName("Create new session")
    void createSession() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("test")) {
            Session session = store.getSession();
            assertEquals("test", session.name());
            assertNull(session.systemPrompt());
            assertNull(session.model());
            assertNotNull(session.createdAt());
        }

        // Session is now a folder with session.db inside
        assertTrue(Files.exists(tempDir.resolve("test/session.db")));
        assertTrue(Files.isDirectory(tempDir.resolve("test/classes")));
        assertTrue(Files.isDirectory(tempDir.resolve("test/sources")));
    }

    @Test
    @DisplayName("Create duplicate session throws")
    void createDuplicateThrows() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("dup")) {
            // Session created
        }

        assertThrows(IllegalArgumentException.class, () -> {
            SQLiteSessionStore.create("dup");
        });
    }

    @Test
    @DisplayName("Open existing session")
    void openSession() throws Exception {
        // Create
        try (SQLiteSessionStore store = SQLiteSessionStore.create("opentest")) {
            store.updateSession("system prompt", "claude-3");
        }

        // Open
        try (SQLiteSessionStore store = SQLiteSessionStore.open("opentest")) {
            Session session = store.getSession();
            assertEquals("opentest", session.name());
            assertEquals("system prompt", session.systemPrompt());
            assertEquals("claude-3", session.model());
        }
    }

    @Test
    @DisplayName("Open non-existent session throws")
    void openNonExistentThrows() {
        assertThrows(IllegalArgumentException.class, () -> {
            SQLiteSessionStore.open("nonexistent");
        });
    }

    @Test
    @DisplayName("OpenOrCreate creates if missing")
    void openOrCreateCreates() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.openOrCreate("new")) {
            assertNotNull(store.getSession());
        }
    }

    @Test
    @DisplayName("OpenOrCreate opens if exists")
    void openOrCreateOpens() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("existing")) {
            store.updateSession("prompt", "model");
        }

        try (SQLiteSessionStore store = SQLiteSessionStore.openOrCreate("existing")) {
            assertEquals("prompt", store.getSession().systemPrompt());
        }
    }

    @Test
    @DisplayName("List sessions")
    void listSessions() throws Exception {
        try (var s1 = SQLiteSessionStore.create("session1")) {}
        try (var s2 = SQLiteSessionStore.create("session2")) {}
        try (var s3 = SQLiteSessionStore.create("session3")) {}

        List<String> sessions = SQLiteSessionStore.listSessions();
        assertEquals(3, sessions.size());
        assertTrue(sessions.contains("session1"));
        assertTrue(sessions.contains("session2"));
        assertTrue(sessions.contains("session3"));
    }

    @Test
    @DisplayName("Delete session")
    void deleteSession() throws Exception {
        try (var store = SQLiteSessionStore.create("todelete")) {}

        // Session is now a folder
        assertTrue(Files.exists(tempDir.resolve("todelete/session.db")));

        SQLiteSessionStore.deleteSession("todelete");

        // Entire folder should be deleted
        assertFalse(Files.exists(tempDir.resolve("todelete")));
    }

    @Test
    @DisplayName("Update session metadata")
    void updateSessionMetadata() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("meta")) {
            store.updateSession("You are helpful", "claude-opus");

            Session session = store.getSession();
            assertEquals("You are helpful", session.systemPrompt());
            assertEquals("claude-opus", session.model());
        }
    }

    @Test
    @DisplayName("Append and load text message")
    void appendAndLoadTextMessage() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("msgs")) {
            Message userMsg = Message.user("Hello");
            Message assistantMsg = Message.assistant("Hi there!");

            store.appendMessage(userMsg);
            store.appendMessage(assistantMsg);

            List<Message> messages = store.loadMessages();
            assertEquals(2, messages.size());
            assertEquals(Role.USER, messages.get(0).role());
            assertEquals("Hello", messages.get(0).getText());
            assertEquals(Role.ASSISTANT, messages.get(1).role());
            assertEquals("Hi there!", messages.get(1).getText());
        }
    }

    @Test
    @DisplayName("Append and load tool use message")
    void appendAndLoadToolUseMessage() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("toolmsgs")) {
            Message toolUse = Message.toolUse("tool_123", "compile", Map.of("className", "Test", "source", "class Test {}"));
            store.appendMessage(toolUse);

            List<Message> messages = store.loadMessages();
            assertEquals(1, messages.size());

            ContentBlock block = messages.get(0).content().get(0);
            assertInstanceOf(ContentBlock.ToolUse.class, block);

            ContentBlock.ToolUse tu = (ContentBlock.ToolUse) block;
            assertEquals("tool_123", tu.id());
            assertEquals("compile", tu.name());
            assertEquals("Test", tu.input().get("className"));
        }
    }

    @Test
    @DisplayName("Append and load tool result message")
    void appendAndLoadToolResultMessage() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("toolresults")) {
            Message result = Message.toolResult("tool_123", "Compiled successfully");
            store.appendMessage(result);

            List<Message> messages = store.loadMessages();
            ContentBlock.ToolResult tr = (ContentBlock.ToolResult) messages.get(0).content().get(0);
            assertEquals("tool_123", tr.toolUseId());
            assertEquals("Compiled successfully", tr.content());
            assertFalse(tr.isError());
        }
    }

    @Test
    @DisplayName("Append and load thinking block")
    void appendAndLoadThinkingBlock() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("thinking")) {
            Message msg = new Message(Role.ASSISTANT, List.of(
                new ContentBlock.Thinking("Let me think about this..."),
                new ContentBlock.Text("Here's my answer")
            ));
            store.appendMessage(msg);

            List<Message> messages = store.loadMessages();
            assertEquals(2, messages.get(0).content().size());
            assertInstanceOf(ContentBlock.Thinking.class, messages.get(0).content().get(0));
            assertInstanceOf(ContentBlock.Text.class, messages.get(0).content().get(1));
        }
    }

    @Test
    @DisplayName("Load recent messages")
    void loadRecentMessages() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("recent")) {
            for (int i = 1; i <= 10; i++) {
                store.appendMessage(Message.user("Message " + i));
            }

            List<Message> recent = store.loadRecentMessages(3);
            assertEquals(3, recent.size());
            assertEquals("Message 8", recent.get(0).getText());
            assertEquals("Message 9", recent.get(1).getText());
            assertEquals("Message 10", recent.get(2).getText());
        }
    }

    @Test
    @DisplayName("Get message count")
    void getMessageCount() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("count")) {
            assertEquals(0, store.getMessageCount());

            store.appendMessage(Message.user("1"));
            store.appendMessage(Message.user("2"));
            store.appendMessage(Message.user("3"));

            assertEquals(3, store.getMessageCount());
        }
    }

    @Test
    @DisplayName("Save and load class state")
    void saveAndLoadClassState() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("classes")) {
            byte[] bytecode = new byte[]{1, 2, 3, 4, 5};
            store.saveClass("com.test.Hello", "CREATED", "class Hello {}", bytecode);

            List<ClassState> classes = store.loadClasses();
            assertEquals(1, classes.size());
            assertEquals("com.test.Hello", classes.get(0).className());
            assertEquals("CREATED", classes.get(0).origin());
            assertEquals("class Hello {}", classes.get(0).sourceText());
            assertArrayEquals(bytecode, classes.get(0).bytecode());
        }
    }

    @Test
    @DisplayName("Update existing class state")
    void updateClassState() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("classupdate")) {
            store.saveClass("com.test.Foo", "CREATED", "class Foo {}", new byte[]{1});
            store.saveClass("com.test.Foo", "MODIFIED", "class Foo { int x; }", new byte[]{1, 2});

            List<ClassState> classes = store.loadClasses();
            assertEquals(1, classes.size());
            assertEquals("MODIFIED", classes.get(0).origin());
            assertEquals("class Foo { int x; }", classes.get(0).sourceText());
        }
    }

    @Test
    @DisplayName("Delete class state")
    void deleteClassState() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("classdelete")) {
            store.saveClass("com.test.ToDelete", "CREATED", "class ToDelete {}", new byte[]{1});
            assertEquals(1, store.loadClasses().size());

            store.deleteClass("com.test.ToDelete");
            assertEquals(0, store.loadClasses().size());
        }
    }

    @Test
    @DisplayName("Record and get token usage")
    void recordAndGetTokenUsage() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("tokens")) {
            TokenUsage initial = store.getTotalUsage();
            assertEquals(0, initial.totalInputTokens());
            assertEquals(0, initial.totalOutputTokens());

            store.recordUsage(100, 50);
            store.recordUsage(200, 150);

            TokenUsage total = store.getTotalUsage();
            assertEquals(300, total.totalInputTokens());
            assertEquals(200, total.totalOutputTokens());
            assertEquals(500, total.totalTokens());
        }
    }

    @Test
    @DisplayName("Messages persist across close/open")
    void messagesPersistAcrossReopen() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("persist")) {
            store.appendMessage(Message.user("Hello"));
            store.appendMessage(Message.assistant("Hi"));
        }

        try (SQLiteSessionStore store = SQLiteSessionStore.open("persist")) {
            List<Message> messages = store.loadMessages();
            assertEquals(2, messages.size());
            assertEquals("Hello", messages.get(0).getText());
            assertEquals("Hi", messages.get(1).getText());
        }
    }

    @Test
    @DisplayName("Classes persist across close/open")
    void classesPersistAcrossReopen() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("classpersist")) {
            store.saveClass("Test", "CREATED", "class Test {}", new byte[]{1, 2, 3});
        }

        try (SQLiteSessionStore store = SQLiteSessionStore.open("classpersist")) {
            List<ClassState> classes = store.loadClasses();
            assertEquals(1, classes.size());
            assertEquals("Test", classes.get(0).className());
        }
    }

    // --- Checkpoint Tests ---

    @Test
    @DisplayName("Create and get checkpoint")
    void createAndGetCheckpoint() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("checkpoint1")) {
            // Add some messages first
            store.appendMessage(Message.user("Hello"));
            store.appendMessage(Message.assistant("Hi"));

            // Create checkpoint
            store.createCheckpoint("Test summary", 2);

            Checkpoint cp = store.getLatestCheckpoint();

            assertNotNull(cp);
            assertEquals("Test summary", cp.summary());
            assertEquals(2, cp.afterMessageId());
            assertNotNull(cp.createdAt());
        }
    }

    @Test
    @DisplayName("Get latest checkpoint returns newest")
    void getLatestCheckpoint_returnsNewest() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("checkpoint2")) {
            store.createCheckpoint("First summary", 5);
            store.createCheckpoint("Second summary", 10);

            Checkpoint cp = store.getLatestCheckpoint();

            assertEquals("Second summary", cp.summary());
            assertEquals(10, cp.afterMessageId());
        }
    }

    @Test
    @DisplayName("Get latest checkpoint returns null when none exist")
    void getLatestCheckpoint_returnsNull_whenNoneExist() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("checkpoint3")) {
            Checkpoint cp = store.getLatestCheckpoint();
            assertNull(cp);
        }
    }

    @Test
    @DisplayName("Load messages after checkpoint")
    void loadMessagesAfterCheckpoint() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("checkpoint4")) {
            // Add 10 messages
            for (int i = 1; i <= 10; i++) {
                store.appendMessage(Message.user("Msg " + i));
            }

            // Get message ID at position 5
            long checkpointMessageId = 5;

            // Create checkpoint after message 5
            store.createCheckpoint("Summary of first 5 messages", checkpointMessageId);

            // Load messages after checkpoint
            List<Message> after = store.loadMessagesAfterCheckpoint();

            assertEquals(5, after.size());
            assertEquals("Msg 6", after.get(0).getText());
            assertEquals("Msg 10", after.get(4).getText());
        }
    }

    @Test
    @DisplayName("Load messages after checkpoint returns all when no checkpoint")
    void loadMessagesAfterCheckpoint_returnsAll_whenNoCheckpoint() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("checkpoint5")) {
            store.appendMessage(Message.user("Msg 1"));
            store.appendMessage(Message.user("Msg 2"));

            List<Message> messages = store.loadMessagesAfterCheckpoint();

            assertEquals(2, messages.size());
        }
    }

    @Test
    @DisplayName("Get last message ID")
    void getLastMessageId() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("checkpoint6")) {
            assertEquals(0, store.getLastMessageId());

            store.appendMessage(Message.user("First"));
            assertTrue(store.getLastMessageId() > 0);

            long firstId = store.getLastMessageId();
            store.appendMessage(Message.user("Second"));
            assertTrue(store.getLastMessageId() > firstId);
        }
    }

    @Test
    @DisplayName("Get message count since")
    void getMessageCountSince() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("checkpoint7")) {
            for (int i = 0; i < 10; i++) {
                store.appendMessage(Message.user("Msg " + i));
            }

            assertEquals(10, store.getMessageCountSince(0));
            assertEquals(5, store.getMessageCountSince(5));
            assertEquals(0, store.getMessageCountSince(10));
        }
    }

    @Test
    @DisplayName("Checkpoints persist across close/open")
    void checkpointsPersistAcrossReopen() throws Exception {
        try (SQLiteSessionStore store = SQLiteSessionStore.create("checkpoint8")) {
            store.createCheckpoint("Persisted summary", 42);
        }

        try (SQLiteSessionStore store = SQLiteSessionStore.open("checkpoint8")) {
            Checkpoint cp = store.getLatestCheckpoint();
            assertNotNull(cp);
            assertEquals("Persisted summary", cp.summary());
            assertEquals(42, cp.afterMessageId());
        }
    }
}
