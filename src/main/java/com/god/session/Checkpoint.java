package com.god.session;

import java.time.Instant;

/**
 * Represents a checkpoint in a session - a summarized snapshot of conversation history.
 * Checkpoints allow context management by compressing older messages into summaries.
 */
public record Checkpoint(
    long id,
    long sessionId,
    long afterMessageId,
    String summary,
    Instant createdAt
) {}
