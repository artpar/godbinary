package com.god;

import com.god.data.Outcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Stores recent outcomes for learning.
 * Fixed-size circular buffer with eviction.
 */
public final class Memory {
    private static final Logger log = LoggerFactory.getLogger(Memory.class);

    private final int maxSize;
    private final Deque<Outcome> outcomes;
    private final Map<String, List<Outcome>> byClass;

    public Memory(int maxSize) {
        this.maxSize = maxSize;
        this.outcomes = new ArrayDeque<>(maxSize);
        this.byClass = new HashMap<>();
    }

    /**
     * Record an outcome. Evicts oldest if at capacity.
     */
    public void record(Outcome outcome) {
        if (outcomes.size() >= maxSize) {
            Outcome evicted = outcomes.removeFirst();
            log.debug("Evicted outcome: {}", evicted.summary());

            // Remove from byClass index
            String className = evicted.patch().targetClass();
            List<Outcome> classOutcomes = byClass.get(className);
            if (classOutcomes != null) {
                classOutcomes.remove(evicted);
            }
        }

        outcomes.addLast(outcome);

        // Index by class
        String className = outcome.patch().targetClass();
        byClass.computeIfAbsent(className, k -> new ArrayList<>()).add(outcome);

        log.info("Recorded: {}", outcome.summary());
    }

    /**
     * Get all recent outcomes (newest last).
     */
    public List<Outcome> recentOutcomes() {
        return List.copyOf(outcomes);
    }

    /**
     * Get outcomes for a specific class.
     */
    public List<Outcome> outcomesFor(String className) {
        return byClass.getOrDefault(className, List.of());
    }

    /**
     * Count successes vs failures.
     */
    public Stats stats() {
        int total = outcomes.size();
        int successes = (int) outcomes.stream().filter(Outcome::success).count();
        return new Stats(total, successes, total - successes);
    }

    public record Stats(int total, int successes, int failures) {
        public double successRate() {
            return total == 0 ? 0.0 : (double) successes / total;
        }
    }

    /**
     * Get lessons learned (from failed outcomes).
     */
    public List<String> lessons() {
        return outcomes.stream()
            .filter(o -> !o.success())
            .map(o -> o.patch().description() + ": " + o.error())
            .toList();
    }
}
