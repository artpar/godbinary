package com.god.data;

import com.god.data.Snapshot.Metrics;

/**
 * Result of applying a patch.
 * Feeds back into Memory for learning.
 */
public record Outcome(
    Patch patch,
    boolean success,
    String error,
    Metrics beforeMetrics,
    Metrics afterMetrics,
    long durationMs
) {
    public static Outcome success(Patch patch, Metrics before, Metrics after, long durationMs) {
        return new Outcome(patch, true, null, before, after, durationMs);
    }

    public static Outcome failure(Patch patch, Metrics before, String error, long durationMs) {
        return new Outcome(patch, false, error, before, null, durationMs);
    }

    public static Outcome failure(Proposal proposal, Exception e) {
        return new Outcome(
            new Patch(proposal.targetClass(), null, null, "Failed: " + proposal.reasoning(), System.currentTimeMillis()),
            false,
            e.getMessage(),
            Metrics.capture(),
            null,
            0
        );
    }

    public static Outcome rollback(Patch patch, String error) {
        return new Outcome(patch, false, "Rolled back: " + error, Metrics.capture(), Metrics.capture(), 0);
    }

    public String summary() {
        return success ? "SUCCESS: " + patch.description() : "FAILED: " + error;
    }
}
