package com.god.session;

import java.time.Instant;
import java.util.Objects;

/**
 * Session metadata record.
 */
public record Session(
    long id,
    String name,
    String systemPrompt,
    String model,
    Instant createdAt,
    Instant updatedAt
) {
    public Session {
        Objects.requireNonNull(name, "name cannot be null");
        Objects.requireNonNull(createdAt, "createdAt cannot be null");
        Objects.requireNonNull(updatedAt, "updatedAt cannot be null");
    }

    /**
     * Create a new session with current timestamp.
     */
    public static Session create(String name) {
        Instant now = Instant.now();
        return new Session(0, name, null, null, now, now);
    }

    /**
     * Create a copy with updated metadata.
     */
    public Session withMetadata(String systemPrompt, String model) {
        return new Session(id, name, systemPrompt, model, createdAt, Instant.now());
    }
}
