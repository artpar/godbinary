package com.god.core;

import java.util.List;
import java.util.Objects;

/**
 * Result of compiling Java source code to bytecode.
 */
public record CompileResult(
    boolean success,
    String className,
    byte[] bytecode,
    List<String> errors,
    List<String> warnings
) {
    public CompileResult {
        Objects.requireNonNull(className);
        errors = errors != null ? List.copyOf(errors) : List.of();
        warnings = warnings != null ? List.copyOf(warnings) : List.of();
        // Defensive copy of bytecode
        bytecode = bytecode != null ? bytecode.clone() : null;
    }

    @Override
    public byte[] bytecode() {
        return bytecode != null ? bytecode.clone() : null;
    }

    /**
     * Create a successful compilation result.
     */
    public static CompileResult success(String className, byte[] bytecode) {
        return new CompileResult(true, className, bytecode, List.of(), List.of());
    }

    /**
     * Create a successful result with warnings.
     */
    public static CompileResult successWithWarnings(String className, byte[] bytecode, List<String> warnings) {
        return new CompileResult(true, className, bytecode, List.of(), warnings);
    }

    /**
     * Create a failure result.
     */
    public static CompileResult failure(String className, String error) {
        return new CompileResult(false, className, null, List.of(error), List.of());
    }

    /**
     * Create a failure result with multiple errors.
     */
    public static CompileResult failure(String className, List<String> errors) {
        return new CompileResult(false, className, null, errors, List.of());
    }

    /**
     * Get combined error message.
     */
    public String getErrorMessage() {
        return String.join("\n", errors);
    }

    /**
     * Check if there are warnings.
     */
    public boolean hasWarnings() {
        return !warnings.isEmpty();
    }
}
