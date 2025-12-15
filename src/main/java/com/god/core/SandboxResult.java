package com.god.core;

import java.util.Objects;

/**
 * Result of testing a class in a sandbox environment.
 */
public record SandboxResult(
    boolean success,
    String className,
    Class<?> loadedClass,
    int methodCount,
    int fieldCount,
    long loadTimeMs,
    String error
) {
    public SandboxResult {
        Objects.requireNonNull(className);
    }

    /**
     * Create a successful sandbox result.
     */
    public static SandboxResult success(String className, Class<?> loadedClass, long loadTimeMs) {
        return new SandboxResult(
            true,
            className,
            loadedClass,
            loadedClass.getDeclaredMethods().length,
            loadedClass.getDeclaredFields().length,
            loadTimeMs,
            null
        );
    }

    /**
     * Create a failure result.
     */
    public static SandboxResult failure(String className, String error, long loadTimeMs) {
        return new SandboxResult(false, className, null, 0, 0, loadTimeMs, error);
    }

    /**
     * Create a failure result from an exception.
     */
    public static SandboxResult failure(String className, Throwable t, long loadTimeMs) {
        return failure(className, t.getClass().getSimpleName() + ": " + t.getMessage(), loadTimeMs);
    }
}
