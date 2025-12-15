package com.god.data;

/**
 * Concrete bytecode transformation.
 * Created from Proposal, applied to live system.
 */
public record Patch(
    String targetClass,
    byte[] originalBytecode,
    byte[] newBytecode,
    String description,
    long timestamp
) {
    public static Patch forNewClass(String className, byte[] bytecode, String description) {
        return new Patch(className, null, bytecode, description, System.currentTimeMillis());
    }

    public static Patch forModification(String className, byte[] original, byte[] modified, String description) {
        return new Patch(className, original, modified, description, System.currentTimeMillis());
    }

    public boolean isNewClass() {
        return originalBytecode == null;
    }
}
