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

    /**
     * Close the store and release resources.
     */
    @Override
    void close();
}
