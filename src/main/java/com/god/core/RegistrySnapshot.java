package com.god.core;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Immutable snapshot of the ClassRegistry at a point in time.
 * Used for passing state to the LLM reasoner without exposing mutable state.
 */
public record RegistrySnapshot(
    long snapshotId,
    long aggregateHash,
    Map<String, ClassEntry> entries,
    List<String> createdClasses,
    List<String> modifiedClasses
) {
    public RegistrySnapshot {
        Objects.requireNonNull(entries);
        entries = Map.copyOf(entries);
        createdClasses = createdClasses != null ? List.copyOf(createdClasses) : List.of();
        modifiedClasses = modifiedClasses != null ? List.copyOf(modifiedClasses) : List.of();
    }

    /**
     * Get list of all class names in the snapshot.
     */
    public List<String> getAllClassNames() {
        return List.copyOf(entries.keySet());
    }

    /**
     * Get entry by class name.
     */
    public ClassEntry get(String className) {
        return entries.get(className);
    }

    /**
     * Check if a class exists in the snapshot.
     */
    public boolean contains(String className) {
        return entries.containsKey(className);
    }

    /**
     * Get count of entries.
     */
    public int size() {
        return entries.size();
    }

    /**
     * Get all entries with source code available.
     */
    public List<ClassEntry> entriesWithSource() {
        return entries.values().stream()
            .filter(ClassEntry::hasSource)
            .collect(Collectors.toList());
    }

    /**
     * Format as summary for LLM context.
     */
    public String toSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Registry Snapshot #").append(snapshotId).append("\n");
        sb.append("Total classes: ").append(entries.size()).append("\n");
        sb.append("Created by GOD: ").append(createdClasses.size()).append("\n");
        sb.append("Modified by GOD: ").append(modifiedClasses.size()).append("\n\n");

        if (!createdClasses.isEmpty()) {
            sb.append("Created classes:\n");
            for (String name : createdClasses) {
                sb.append("  - ").append(name).append("\n");
            }
        }

        if (!modifiedClasses.isEmpty()) {
            sb.append("Modified classes:\n");
            for (String name : modifiedClasses) {
                sb.append("  - ").append(name).append("\n");
            }
        }

        return sb.toString();
    }

    /**
     * Builder for creating snapshots.
     */
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private long snapshotId;
        private long aggregateHash;
        private Map<String, ClassEntry> entries = Map.of();
        private List<String> createdClasses = List.of();
        private List<String> modifiedClasses = List.of();

        public Builder snapshotId(long snapshotId) {
            this.snapshotId = snapshotId;
            return this;
        }

        public Builder aggregateHash(long aggregateHash) {
            this.aggregateHash = aggregateHash;
            return this;
        }

        public Builder entries(Map<String, ClassEntry> entries) {
            this.entries = entries;
            return this;
        }

        public Builder createdClasses(List<String> createdClasses) {
            this.createdClasses = createdClasses;
            return this;
        }

        public Builder modifiedClasses(List<String> modifiedClasses) {
            this.modifiedClasses = modifiedClasses;
            return this;
        }

        public RegistrySnapshot build() {
            return new RegistrySnapshot(snapshotId, aggregateHash, entries, createdClasses, modifiedClasses);
        }
    }
}
