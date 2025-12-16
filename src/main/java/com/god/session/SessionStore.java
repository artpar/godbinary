package com.god.session;

import com.god.llm.message.Message;

import java.util.List;

/**
 * Interface for session persistence.
 */
public interface SessionStore extends AutoCloseable {

    /**
     * Get session metadata.
     */
    Session getSession();

    /**
     * Update session metadata.
     */
    void updateSession(String systemPrompt, String model);

    /**
     * Append a message to the conversation.
     * @return the message ID
     */
    long appendMessage(Message message);

    /**
     * Load all messages in order.
     */
    List<Message> loadMessages();

    /**
     * Load the most recent N messages.
     */
    List<Message> loadRecentMessages(int limit);

    /**
     * Get total message count.
     */
    int getMessageCount();

    /**
     * Save or update class state.
     */
    void saveClass(String className, String origin, String sourceText, byte[] bytecode);

    /**
     * Delete a class from state.
     */
    void deleteClass(String className);

    /**
     * Load all class states.
     */
    List<ClassState> loadClasses();

    /**
     * Record token usage for a request.
     */
    void recordUsage(int inputTokens, int outputTokens);

    /**
     * Get total token usage for the session.
     */
    TokenUsage getTotalUsage();

    // --- Checkpoint Management ---

    /**
     * Create a checkpoint with a summary of messages up to afterMessageId.
     *
     * @param summary        the summarized content
     * @param afterMessageId the message ID after which this checkpoint applies
     */
    void createCheckpoint(String summary, long afterMessageId);

    /**
     * Get the latest checkpoint for this session.
     *
     * @return the most recent checkpoint, or null if none exists
     */
    Checkpoint getLatestCheckpoint();

    /**
     * Load messages that occurred after the latest checkpoint.
     * If no checkpoint exists, returns all messages.
     *
     * @return list of messages after the checkpoint
     */
    List<Message> loadMessagesAfterCheckpoint();

    /**
     * Get the ID of the most recent message.
     *
     * @return the last message ID, or 0 if no messages
     */
    long getLastMessageId();

    /**
     * Get count of messages since a given message ID.
     *
     * @param afterMessageId the message ID to count from
     * @return count of messages with id > afterMessageId
     */
    int getMessageCountSince(long afterMessageId);

    // --- Memory Management ---

    /**
     * Save or update a memory entry.
     *
     * @param path    the memory path (e.g., "/memories/notes.txt")
     * @param content the content to store
     */
    void saveMemory(String path, String content);

    /**
     * Load a memory entry by path.
     *
     * @param path the memory path
     * @return the content, or null if not found
     */
    String loadMemory(String path);

    /**
     * List all memory paths.
     *
     * @return list of memory paths
     */
    List<String> listMemories();

    /**
     * Delete a memory entry.
     *
     * @param path the memory path to delete
     */
    void deleteMemory(String path);

    /**
     * Rename a memory entry.
     *
     * @param oldPath the current path
     * @param newPath the new path
     */
    void renameMemory(String oldPath, String newPath);

    /**
     * Close the store and release resources.
     */
    @Override
    void close();
}
