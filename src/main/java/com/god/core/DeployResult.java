package com.god.core;

import java.util.Objects;

/**
 * Result of deploying a class to a classloader.
 */
public record DeployResult(
    boolean success,
    String className,
    Class<?> loadedClass,
    String error
) {
    public DeployResult {
        Objects.requireNonNull(className);
    }

    /**
     * Create a successful deployment result.
     */
    public static DeployResult success(String className, Class<?> loadedClass) {
        return new DeployResult(true, className, loadedClass, null);
    }

    /**
     * Create a failure result.
     */
    public static DeployResult failure(String className, String error) {
        return new DeployResult(false, className, null, error);
    }

    /**
     * Create a failure result from a throwable.
     */
    public static DeployResult failure(String className, Throwable t) {
        return new DeployResult(false, className, null,
            t.getClass().getSimpleName() + ": " + t.getMessage());
    }
}
