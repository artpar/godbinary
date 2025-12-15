package com.god.data;

import java.util.List;
import java.util.Map;

/**
 * Complete system state at a point in time.
 * Passed to Cortex for reasoning.
 */
public record Snapshot(
    Map<String, ClassInfo> classes,
    List<String> capabilities,
    List<Goal> activeGoals,
    Metrics metrics,
    List<Outcome> recentOutcomes
) {
    public record ClassInfo(
        String name,
        byte[] bytecode,
        String decompiledSource,
        List<MethodSig> methods,
        List<String> dependencies
    ) {}

    public record MethodSig(
        String name,
        String descriptor,
        boolean isModifiable
    ) {}

    public record Metrics(
        long heapUsed,
        int threadCount,
        Map<String, Long> customMetrics
    ) {
        public static Metrics capture() {
            Runtime rt = Runtime.getRuntime();
            return new Metrics(
                rt.totalMemory() - rt.freeMemory(),
                Thread.activeCount(),
                Map.of()
            );
        }
    }

    public record Goal(
        String id,
        String description,
        GoalType type
    ) {}

    public enum GoalType {
        REACTIVE,
        PROACTIVE,
        EVOLUTIONARY
    }

    public static Snapshot empty() {
        return new Snapshot(Map.of(), List.of(), List.of(), Metrics.capture(), List.of());
    }
}
