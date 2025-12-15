package com.god.session;

import java.time.Instant;
import java.util.Objects;

/**
 * Persisted class state record.
 */
public record ClassState(
    long id,
    String className,
    String origin,
    String sourceText,
    byte[] bytecode,
    Instant updatedAt
) {
    public ClassState {
        Objects.requireNonNull(className, "className cannot be null");
        Objects.requireNonNull(origin, "origin cannot be null");
        Objects.requireNonNull(updatedAt, "updatedAt cannot be null");
    }

    /**
     * Create a new class state entry.
     */
    public static ClassState create(String className, String origin, String sourceText, byte[] bytecode) {
        return new ClassState(0, className, origin, sourceText, bytecode, Instant.now());
    }

    @Override
    public byte[] bytecode() {
        return bytecode != null ? bytecode.clone() : null;
    }
}
