package com.god.core;

import com.github.javaparser.ast.CompilationUnit;

import java.util.Optional;

/**
 * Single source of truth for all class tracking in GOD Binary.
 * Replaces dual tracking in Introspector + Modifier.
 */
public interface ClassRegistry {

    /**
     * Register a newly created class.
     *
     * @param name      fully qualified class name
     * @param bytecode  compiled bytecode
     * @param source    source code (may be null for built-ins)
     * @param ast       parsed AST (may be null)
     */
    void registerCreated(String name, byte[] bytecode, String source, CompilationUnit ast);

    /**
     * Register a built-in class (existing before GOD started).
     */
    void registerBuiltIn(String name, byte[] bytecode);

    /**
     * Register a modified class (overwrites existing entry).
     */
    void registerModified(String name, byte[] bytecode, String source, CompilationUnit ast);

    /**
     * Get class entry by name.
     */
    Optional<ClassEntry> get(String name);

    /**
     * Get parsed AST for a class.
     */
    Optional<CompilationUnit> getAST(String name);

    /**
     * Get source code for a class.
     */
    Optional<String> getSource(String name);

    /**
     * Get bytecode for a class.
     */
    Optional<byte[]> getBytecode(String name);

    /**
     * Check if a class exists in the registry.
     */
    boolean contains(String name);

    /**
     * Check if the class was created by GOD.
     */
    boolean isCreatedByGod(String name);

    /**
     * Check if the class was modified by GOD.
     */
    boolean isModifiedByGod(String name);

    /**
     * Take a full snapshot of the registry.
     */
    RegistrySnapshot snapshot();

    /**
     * Take an incremental snapshot since the given hash.
     * Returns only entries that have changed.
     */
    RegistrySnapshot snapshotSince(long previousHash);

    /**
     * Get current aggregate hash (for change detection).
     */
    long currentHash();

    /**
     * Get count of all registered classes.
     */
    int size();

    /**
     * Clear all entries (for testing).
     */
    void clear();
}
