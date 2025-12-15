package com.god.agent;

import java.lang.instrument.Instrumentation;

/**
 * Java Agent for bytecode instrumentation.
 * Provides access to class redefinition capabilities.
 */
public final class Agent {
    private static volatile Instrumentation instrumentation;

    /**
     * Premain entry point - called when JVM starts with -javaagent.
     */
    public static void premain(String args, Instrumentation inst) {
        instrumentation = inst;
        System.out.println("[Agent] Instrumentation attached via premain");
    }

    /**
     * Agentmain entry point - called for dynamic attach.
     */
    public static void agentmain(String args, Instrumentation inst) {
        instrumentation = inst;
        System.out.println("[Agent] Instrumentation attached via agentmain");
    }

    /**
     * Get the Instrumentation instance.
     * Used by Modifier for class redefinition.
     */
    public static Instrumentation getInstrumentation() {
        if (instrumentation == null) {
            throw new IllegalStateException("Agent not initialized. Run with -javaagent flag.");
        }
        return instrumentation;
    }

    /**
     * Check if instrumentation is available.
     */
    public static boolean isAvailable() {
        return instrumentation != null;
    }

    /**
     * Check if class redefinition is supported.
     */
    public static boolean canRedefineClasses() {
        return instrumentation != null && instrumentation.isRedefineClassesSupported();
    }

    /**
     * Check if class retransformation is supported.
     */
    public static boolean canRetransformClasses() {
        return instrumentation != null && instrumentation.isRetransformClassesSupported();
    }
}
