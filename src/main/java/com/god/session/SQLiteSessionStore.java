package com.god.session;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.god.llm.message.ContentBlock;
import com.god.llm.message.Message;
import com.god.llm.message.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * SQLite-based session persistence with folder structure.
 *
 * Each session is stored as a folder containing:
 * - session.db: SQLite database for messages, metadata, and class info
 * - classes/: Directory with compiled .class files
 * - sources/: Directory with .java source files
 */
public class SQLiteSessionStore implements SessionStore {
    private static final Logger log = LoggerFactory.getLogger(SQLiteSessionStore.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    private static Path sessionsDir = Path.of("data", "sessions");

    private final Connection connection;
    private final String sessionName;
    private final Path sessionDir;
    private final Path classesDir;
    private final Path sourcesDir;
    private long sessionId;

    private SQLiteSessionStore(Connection connection, String sessionName, Path sessionDir, long sessionId) {
        this.connection = connection;
        this.sessionName = sessionName;
        this.sessionDir = sessionDir;
        this.classesDir = sessionDir.resolve("classes");
        this.sourcesDir = sessionDir.resolve("sources");
        this.sessionId = sessionId;
    }

    /**
     * Get the session directory path.
     */
    public Path getSessionDir() {
        return sessionDir;
    }

    /**
     * Get the classes directory path.
     */
    public Path getClassesDir() {
        return classesDir;
    }

    /**
     * Get the sources directory path.
     */
    public Path getSourcesDir() {
        return sourcesDir;
    }

    /**
     * Set the sessions directory (for testing).
     */
    public static void setSessionsDir(Path dir) {
        sessionsDir = dir;
    }

    /**
     * Get the sessions directory.
     */
    public static Path getSessionsDir() {
        return sessionsDir;
    }

    /**
     * Create a new session.
     */
    public static SQLiteSessionStore create(String name) throws SQLException, IOException {
        return create(name, sessionsDir);
    }

    /**
     * Create a new session in a specific base directory.
     */
    public static SQLiteSessionStore create(String name, Path baseDir) throws SQLException, IOException {
        Files.createDirectories(baseDir);

        // Session is a folder
        Path sessionDir = baseDir.resolve(name);
        if (Files.exists(sessionDir)) {
            throw new IllegalArgumentException("Session already exists: " + name);
        }

        // Create session folder structure
        Files.createDirectories(sessionDir);
        Files.createDirectories(sessionDir.resolve("classes"));
        Files.createDirectories(sessionDir.resolve("sources"));

        Path dbPath = sessionDir.resolve("session.db");
        String url = "jdbc:sqlite:" + dbPath.toAbsolutePath();
        Connection conn = DriverManager.getConnection(url);

        initSchema(conn);

        // Insert session record
        Instant now = Instant.now();
        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO session (name, created_at, updated_at) VALUES (?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            stmt.setString(1, name);
            stmt.setString(2, now.toString());
            stmt.setString(3, now.toString());
            stmt.executeUpdate();

            try (ResultSet rs = stmt.getGeneratedKeys()) {
                rs.next();
                long sessionId = rs.getLong(1);
                log.info("Created session: {} (id={})", name, sessionId);
                return new SQLiteSessionStore(conn, name, sessionDir, sessionId);
            }
        }
    }

    /**
     * Open an existing session.
     */
    public static SQLiteSessionStore open(String name) throws SQLException, IOException {
        return open(name, sessionsDir);
    }

    /**
     * Open an existing session from a specific base directory.
     */
    public static SQLiteSessionStore open(String name, Path baseDir) throws SQLException, IOException {
        Path sessionDir = baseDir.resolve(name);

        if (!Files.exists(sessionDir) || !Files.isDirectory(sessionDir)) {
            throw new IllegalArgumentException("Session does not exist: " + name);
        }

        Path dbPath = sessionDir.resolve("session.db");
        if (!Files.exists(dbPath)) {
            throw new IllegalArgumentException("Session database not found: " + dbPath);
        }

        // Ensure classes and sources directories exist
        Files.createDirectories(sessionDir.resolve("classes"));
        Files.createDirectories(sessionDir.resolve("sources"));

        String url = "jdbc:sqlite:" + dbPath.toAbsolutePath();
        Connection conn = DriverManager.getConnection(url);

        // Get session ID
        try (PreparedStatement stmt = conn.prepareStatement(
                "SELECT id FROM session WHERE name = ?")) {
            stmt.setString(1, name);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    long sessionId = rs.getLong("id");
                    log.info("Opened session: {} (id={})", name, sessionId);
                    return new SQLiteSessionStore(conn, name, sessionDir, sessionId);
                } else {
                    conn.close();
                    throw new IllegalStateException("Session record not found: " + name);
                }
            }
        }
    }

    /**
     * Open existing session or create if it doesn't exist.
     */
    public static SQLiteSessionStore openOrCreate(String name) throws SQLException, IOException {
        return openOrCreate(name, sessionsDir);
    }

    /**
     * Open existing session or create if it doesn't exist from a specific base directory.
     */
    public static SQLiteSessionStore openOrCreate(String name, Path baseDir) throws SQLException, IOException {
        Path sessionDir = baseDir.resolve(name);
        if (Files.exists(sessionDir) && Files.isDirectory(sessionDir)) {
            return open(name, baseDir);
        } else {
            return create(name, baseDir);
        }
    }

    /**
     * List all available sessions.
     */
    public static List<String> listSessions() throws IOException {
        return listSessions(sessionsDir);
    }

    /**
     * List all available sessions from a specific base directory.
     */
    public static List<String> listSessions(Path baseDir) throws IOException {
        if (!Files.exists(baseDir)) {
            return List.of();
        }

        List<String> sessions = new ArrayList<>();
        try (var stream = Files.list(baseDir)) {
            stream.filter(Files::isDirectory)
                  .filter(p -> Files.exists(p.resolve("session.db")))
                  .forEach(p -> sessions.add(p.getFileName().toString()));
        }
        return sessions;
    }

    /**
     * Delete a session.
     */
    public static void deleteSession(String name) throws IOException {
        deleteSession(name, sessionsDir);
    }

    /**
     * Delete a session from a specific base directory.
     */
    public static void deleteSession(String name, Path baseDir) throws IOException {
        Path sessionDir = baseDir.resolve(name);
        if (Files.exists(sessionDir) && Files.isDirectory(sessionDir)) {
            // Delete all files in the session folder recursively
            Files.walk(sessionDir)
                .sorted((a, b) -> -a.compareTo(b)) // Delete children first
                .forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException e) {
                        log.warn("Failed to delete: {}", p, e);
                    }
                });
        }
        log.info("Deleted session: {}", name);
    }

    private static void initSchema(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS session (
                    id INTEGER PRIMARY KEY,
                    name TEXT UNIQUE NOT NULL,
                    system_prompt TEXT,
                    model TEXT,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """);

            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS message (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    session_id INTEGER NOT NULL REFERENCES session(id),
                    role TEXT NOT NULL,
                    created_at TEXT NOT NULL
                )
                """);

            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS content_block (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    message_id INTEGER NOT NULL REFERENCES message(id),
                    seq INTEGER NOT NULL,
                    block_type TEXT NOT NULL,
                    content TEXT NOT NULL
                )
                """);

            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS class_state (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    session_id INTEGER NOT NULL REFERENCES session(id),
                    class_name TEXT NOT NULL,
                    origin TEXT NOT NULL,
                    source_text TEXT,
                    bytecode BLOB,
                    updated_at TEXT NOT NULL,
                    UNIQUE(session_id, class_name)
                )
                """);

            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS token_usage (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    session_id INTEGER NOT NULL REFERENCES session(id),
                    input_tokens INTEGER NOT NULL,
                    output_tokens INTEGER NOT NULL,
                    created_at TEXT NOT NULL
                )
                """);

            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS checkpoint (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    session_id INTEGER NOT NULL REFERENCES session(id),
                    after_message_id INTEGER NOT NULL,
                    summary TEXT NOT NULL,
                    created_at TEXT NOT NULL
                )
                """);

            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS memory (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    session_id INTEGER NOT NULL REFERENCES session(id),
                    path TEXT NOT NULL,
                    content TEXT NOT NULL,
                    updated_at TEXT NOT NULL,
                    UNIQUE(session_id, path)
                )
                """);

            stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_message_session ON message(session_id)");
            stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_checkpoint_session ON checkpoint(session_id)");
            stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_content_message ON content_block(message_id)");
            stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_class_session ON class_state(session_id)");
            stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_memory_session ON memory(session_id)");
        }
    }

    @Override
    public Session getSession() {
        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT * FROM session WHERE id = ?")) {
            stmt.setLong(1, sessionId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return new Session(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("system_prompt"),
                        rs.getString("model"),
                        Instant.parse(rs.getString("created_at")),
                        Instant.parse(rs.getString("updated_at"))
                    );
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to get session", e);
        }
        throw new IllegalStateException("Session not found: " + sessionId);
    }

    @Override
    public void updateSession(String systemPrompt, String model) {
        try (PreparedStatement stmt = connection.prepareStatement(
                "UPDATE session SET system_prompt = ?, model = ?, updated_at = ? WHERE id = ?")) {
            stmt.setString(1, systemPrompt);
            stmt.setString(2, model);
            stmt.setString(3, Instant.now().toString());
            stmt.setLong(4, sessionId);
            stmt.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to update session", e);
        }
    }

    @Override
    public long appendMessage(Message message) {
        try {
            connection.setAutoCommit(false);

            // Insert message
            long messageId;
            try (PreparedStatement stmt = connection.prepareStatement(
                    "INSERT INTO message (session_id, role, created_at) VALUES (?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                stmt.setLong(1, sessionId);
                stmt.setString(2, message.role().name());
                stmt.setString(3, Instant.now().toString());
                stmt.executeUpdate();

                try (ResultSet rs = stmt.getGeneratedKeys()) {
                    rs.next();
                    messageId = rs.getLong(1);
                }
            }

            // Insert content blocks
            try (PreparedStatement stmt = connection.prepareStatement(
                    "INSERT INTO content_block (message_id, seq, block_type, content) VALUES (?, ?, ?, ?)")) {
                int seq = 0;
                for (ContentBlock block : message.content()) {
                    stmt.setLong(1, messageId);
                    stmt.setInt(2, seq++);
                    stmt.setString(3, getBlockType(block));
                    stmt.setString(4, serializeBlock(block));
                    stmt.addBatch();
                }
                stmt.executeBatch();
            }

            // Update session timestamp
            try (PreparedStatement stmt = connection.prepareStatement(
                    "UPDATE session SET updated_at = ? WHERE id = ?")) {
                stmt.setString(1, Instant.now().toString());
                stmt.setLong(2, sessionId);
                stmt.executeUpdate();
            }

            connection.commit();
            return messageId;

        } catch (SQLException | JsonProcessingException e) {
            try {
                connection.rollback();
            } catch (SQLException ex) {
                // ignore
            }
            throw new RuntimeException("Failed to append message", e);
        } finally {
            try {
                connection.setAutoCommit(true);
            } catch (SQLException e) {
                // ignore
            }
        }
    }

    @Override
    public List<Message> loadMessages() {
        return loadMessagesInternal(null);
    }

    @Override
    public List<Message> loadRecentMessages(int limit) {
        return loadMessagesInternal(limit);
    }

    private List<Message> loadMessagesInternal(Integer limit) {
        List<Message> messages = new ArrayList<>();

        String sql = limit != null
            ? "SELECT id, role FROM message WHERE session_id = ? ORDER BY id DESC LIMIT ?"
            : "SELECT id, role FROM message WHERE session_id = ? ORDER BY id ASC";

        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setLong(1, sessionId);
            if (limit != null) {
                stmt.setInt(2, limit);
            }

            List<Long> messageIds = new ArrayList<>();
            List<Role> roles = new ArrayList<>();

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    messageIds.add(rs.getLong("id"));
                    roles.add(Role.valueOf(rs.getString("role")));
                }
            }

            // Reverse if we got them in DESC order
            if (limit != null) {
                java.util.Collections.reverse(messageIds);
                java.util.Collections.reverse(roles);
            }

            // Load content blocks for each message
            for (int i = 0; i < messageIds.size(); i++) {
                List<ContentBlock> blocks = loadContentBlocks(messageIds.get(i));
                messages.add(new Message(roles.get(i), blocks));
            }

        } catch (SQLException e) {
            throw new RuntimeException("Failed to load messages", e);
        }

        return messages;
    }

    private List<ContentBlock> loadContentBlocks(long messageId) throws SQLException {
        List<ContentBlock> blocks = new ArrayList<>();

        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT block_type, content FROM content_block WHERE message_id = ? ORDER BY seq")) {
            stmt.setLong(1, messageId);

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String type = rs.getString("block_type");
                    String content = rs.getString("content");
                    blocks.add(deserializeBlock(type, content));
                }
            }
        }

        return blocks;
    }

    @Override
    public int getMessageCount() {
        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT COUNT(*) FROM message WHERE session_id = ?")) {
            stmt.setLong(1, sessionId);
            try (ResultSet rs = stmt.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to get message count", e);
        }
    }

    @Override
    public void saveClass(String className, String origin, String sourceText, byte[] bytecode) {
        // Save to SQLite
        try (PreparedStatement stmt = connection.prepareStatement("""
                INSERT INTO class_state (session_id, class_name, origin, source_text, bytecode, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT(session_id, class_name) DO UPDATE SET
                    origin = excluded.origin,
                    source_text = excluded.source_text,
                    bytecode = excluded.bytecode,
                    updated_at = excluded.updated_at
                """)) {
            stmt.setLong(1, sessionId);
            stmt.setString(2, className);
            stmt.setString(3, origin);
            stmt.setString(4, sourceText);
            stmt.setBytes(5, bytecode);
            stmt.setString(6, Instant.now().toString());
            stmt.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save class to database", e);
        }

        // Also write files to disk
        try {
            // Convert class name to path: com.example.Foo -> com/example/Foo
            String classPath = className.replace('.', '/');

            // Write .class file
            if (bytecode != null && bytecode.length > 0) {
                Path classFile = classesDir.resolve(classPath + ".class");
                Files.createDirectories(classFile.getParent());
                Files.write(classFile, bytecode);
                log.debug("Wrote class file: {}", classFile);
            }

            // Write .java source file
            if (sourceText != null && !sourceText.isBlank()) {
                Path sourceFile = sourcesDir.resolve(classPath + ".java");
                Files.createDirectories(sourceFile.getParent());
                Files.writeString(sourceFile, sourceText);
                log.debug("Wrote source file: {}", sourceFile);
            }
        } catch (IOException e) {
            log.warn("Failed to write class files to disk: {}", e.getMessage());
            // Don't fail the operation - SQLite storage is the primary persistence
        }
    }

    @Override
    public void deleteClass(String className) {
        // Delete from SQLite
        try (PreparedStatement stmt = connection.prepareStatement(
                "DELETE FROM class_state WHERE session_id = ? AND class_name = ?")) {
            stmt.setLong(1, sessionId);
            stmt.setString(2, className);
            stmt.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to delete class from database", e);
        }

        // Also delete files from disk
        try {
            String classPath = className.replace('.', '/');

            Path classFile = classesDir.resolve(classPath + ".class");
            Files.deleteIfExists(classFile);

            Path sourceFile = sourcesDir.resolve(classPath + ".java");
            Files.deleteIfExists(sourceFile);

            log.debug("Deleted class files for: {}", className);
        } catch (IOException e) {
            log.warn("Failed to delete class files from disk: {}", e.getMessage());
        }
    }

    @Override
    public List<ClassState> loadClasses() {
        List<ClassState> classes = new ArrayList<>();

        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT * FROM class_state WHERE session_id = ?")) {
            stmt.setLong(1, sessionId);

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    classes.add(new ClassState(
                        rs.getLong("id"),
                        rs.getString("class_name"),
                        rs.getString("origin"),
                        rs.getString("source_text"),
                        rs.getBytes("bytecode"),
                        Instant.parse(rs.getString("updated_at"))
                    ));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load classes", e);
        }

        return classes;
    }

    @Override
    public void recordUsage(int inputTokens, int outputTokens) {
        try (PreparedStatement stmt = connection.prepareStatement(
                "INSERT INTO token_usage (session_id, input_tokens, output_tokens, created_at) VALUES (?, ?, ?, ?)")) {
            stmt.setLong(1, sessionId);
            stmt.setInt(2, inputTokens);
            stmt.setInt(3, outputTokens);
            stmt.setString(4, Instant.now().toString());
            stmt.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to record usage", e);
        }
    }

    @Override
    public TokenUsage getTotalUsage() {
        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT COALESCE(SUM(input_tokens), 0) as input, COALESCE(SUM(output_tokens), 0) as output FROM token_usage WHERE session_id = ?")) {
            stmt.setLong(1, sessionId);
            try (ResultSet rs = stmt.executeQuery()) {
                rs.next();
                return new TokenUsage(rs.getLong("input"), rs.getLong("output"));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to get usage", e);
        }
    }

    // --- Checkpoint Management ---

    @Override
    public void createCheckpoint(String summary, long afterMessageId) {
        try (PreparedStatement stmt = connection.prepareStatement(
                "INSERT INTO checkpoint (session_id, after_message_id, summary, created_at) VALUES (?, ?, ?, ?)")) {
            stmt.setLong(1, sessionId);
            stmt.setLong(2, afterMessageId);
            stmt.setString(3, summary);
            stmt.setString(4, Instant.now().toString());
            stmt.executeUpdate();
            log.info("Created checkpoint after message {} for session {}", afterMessageId, sessionId);
        } catch (SQLException e) {
            throw new RuntimeException("Failed to create checkpoint", e);
        }
    }

    @Override
    public Checkpoint getLatestCheckpoint() {
        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT * FROM checkpoint WHERE session_id = ? ORDER BY id DESC LIMIT 1")) {
            stmt.setLong(1, sessionId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return new Checkpoint(
                        rs.getLong("id"),
                        rs.getLong("session_id"),
                        rs.getLong("after_message_id"),
                        rs.getString("summary"),
                        Instant.parse(rs.getString("created_at"))
                    );
                }
                return null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to get latest checkpoint", e);
        }
    }

    @Override
    public List<Message> loadMessagesAfterCheckpoint() {
        Checkpoint checkpoint = getLatestCheckpoint();
        if (checkpoint == null) {
            return loadMessages();
        }

        List<Message> messages = new ArrayList<>();
        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT id, role FROM message WHERE session_id = ? AND id > ? ORDER BY id ASC")) {
            stmt.setLong(1, sessionId);
            stmt.setLong(2, checkpoint.afterMessageId());

            List<Long> messageIds = new ArrayList<>();
            List<Role> roles = new ArrayList<>();

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    messageIds.add(rs.getLong("id"));
                    roles.add(Role.valueOf(rs.getString("role")));
                }
            }

            for (int i = 0; i < messageIds.size(); i++) {
                List<ContentBlock> blocks = loadContentBlocks(messageIds.get(i));
                messages.add(new Message(roles.get(i), blocks));
            }

        } catch (SQLException e) {
            throw new RuntimeException("Failed to load messages after checkpoint", e);
        }

        return messages;
    }

    @Override
    public long getLastMessageId() {
        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT MAX(id) as max_id FROM message WHERE session_id = ?")) {
            stmt.setLong(1, sessionId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getLong("max_id");
                }
                return 0;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to get last message id", e);
        }
    }

    @Override
    public int getMessageCountSince(long afterMessageId) {
        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT COUNT(*) FROM message WHERE session_id = ? AND id > ?")) {
            stmt.setLong(1, sessionId);
            stmt.setLong(2, afterMessageId);
            try (ResultSet rs = stmt.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to get message count since", e);
        }
    }

    // --- Memory Management ---

    @Override
    public void saveMemory(String path, String content) {
        try (PreparedStatement stmt = connection.prepareStatement("""
                INSERT INTO memory (session_id, path, content, updated_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(session_id, path) DO UPDATE SET
                    content = excluded.content,
                    updated_at = excluded.updated_at
                """)) {
            stmt.setLong(1, sessionId);
            stmt.setString(2, path);
            stmt.setString(3, content);
            stmt.setString(4, Instant.now().toString());
            stmt.executeUpdate();
            log.debug("Saved memory: {}", path);
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save memory", e);
        }
    }

    @Override
    public String loadMemory(String path) {
        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT content FROM memory WHERE session_id = ? AND path = ?")) {
            stmt.setLong(1, sessionId);
            stmt.setString(2, path);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("content");
                }
                return null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load memory", e);
        }
    }

    @Override
    public List<String> listMemories() {
        List<String> paths = new ArrayList<>();
        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT path FROM memory WHERE session_id = ? ORDER BY path")) {
            stmt.setLong(1, sessionId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    paths.add(rs.getString("path"));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to list memories", e);
        }
        return paths;
    }

    @Override
    public void deleteMemory(String path) {
        try (PreparedStatement stmt = connection.prepareStatement(
                "DELETE FROM memory WHERE session_id = ? AND path = ?")) {
            stmt.setLong(1, sessionId);
            stmt.setString(2, path);
            stmt.executeUpdate();
            log.debug("Deleted memory: {}", path);
        } catch (SQLException e) {
            throw new RuntimeException("Failed to delete memory", e);
        }
    }

    @Override
    public void renameMemory(String oldPath, String newPath) {
        try (PreparedStatement stmt = connection.prepareStatement(
                "UPDATE memory SET path = ?, updated_at = ? WHERE session_id = ? AND path = ?")) {
            stmt.setString(1, newPath);
            stmt.setString(2, Instant.now().toString());
            stmt.setLong(3, sessionId);
            stmt.setString(4, oldPath);
            int updated = stmt.executeUpdate();
            if (updated == 0) {
                throw new IllegalArgumentException("Memory not found: " + oldPath);
            }
            log.debug("Renamed memory: {} -> {}", oldPath, newPath);
        } catch (SQLException e) {
            throw new RuntimeException("Failed to rename memory", e);
        }
    }

    @Override
    public void close() {
        try {
            connection.close();
            log.info("Closed session: {}", sessionName);
        } catch (SQLException e) {
            log.error("Error closing session", e);
        }
    }

    // --- Serialization helpers ---

    private String getBlockType(ContentBlock block) {
        return switch (block) {
            case ContentBlock.Text t -> "text";
            case ContentBlock.ToolUse t -> "tool_use";
            case ContentBlock.ToolResult t -> "tool_result";
            case ContentBlock.Thinking t -> "thinking";
        };
    }

    private String serializeBlock(ContentBlock block) throws JsonProcessingException {
        return switch (block) {
            case ContentBlock.Text t -> objectMapper.writeValueAsString(Map.of("text", t.text()));
            case ContentBlock.ToolUse t -> objectMapper.writeValueAsString(Map.of(
                "id", t.id(),
                "name", t.name(),
                "input", t.input()
            ));
            case ContentBlock.ToolResult t -> objectMapper.writeValueAsString(Map.of(
                "tool_use_id", t.toolUseId(),
                "content", t.content(),
                "is_error", t.isError()
            ));
            case ContentBlock.Thinking t -> objectMapper.writeValueAsString(Map.of("thinking", t.thinking()));
        };
    }

    @SuppressWarnings("unchecked")
    private ContentBlock deserializeBlock(String type, String json) {
        try {
            Map<String, Object> map = objectMapper.readValue(json, new TypeReference<>() {});
            return switch (type) {
                case "text" -> new ContentBlock.Text((String) map.get("text"));
                case "tool_use" -> new ContentBlock.ToolUse(
                    (String) map.get("id"),
                    (String) map.get("name"),
                    (Map<String, Object>) map.get("input")
                );
                case "tool_result" -> new ContentBlock.ToolResult(
                    (String) map.get("tool_use_id"),
                    (String) map.get("content"),
                    (Boolean) map.get("is_error")
                );
                case "thinking" -> new ContentBlock.Thinking((String) map.get("thinking"));
                default -> throw new IllegalArgumentException("Unknown block type: " + type);
            };
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to deserialize content block", e);
        }
    }
}
