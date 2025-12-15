package com.god.core;

import com.github.javaparser.ast.CompilationUnit;

import java.util.List;
import java.util.Objects;

/**
 * Immutable entry representing a class in the registry.
 * Contains bytecode, source, AST, and metadata.
 */
public record ClassEntry(
    String name,
    byte[] bytecode,
    String sourceText,
    CompilationUnit ast,
    ClassOrigin origin,
    long contentHash,
    List<String> dependencies
) {
    public ClassEntry {
        Objects.requireNonNull(name, "name required");
        Objects.requireNonNull(origin, "origin required");
        // Defensive copy
        bytecode = bytecode != null ? bytecode.clone() : null;
        dependencies = dependencies != null ? List.copyOf(dependencies) : List.of();
    }

    @Override
    public byte[] bytecode() {
        return bytecode != null ? bytecode.clone() : null;
    }

    /**
     * Check if this entry has source code available.
     */
    public boolean hasSource() {
        return sourceText != null && !sourceText.isBlank();
    }

    /**
     * Check if this entry has a parsed AST available.
     */
    public boolean hasAST() {
        return ast != null;
    }

    /**
     * Create a new entry with updated bytecode and source.
     */
    public ClassEntry withBytecodeAndSource(byte[] newBytecode, String newSource, CompilationUnit newAst) {
        return new ClassEntry(
            name,
            newBytecode,
            newSource,
            newAst,
            origin == ClassOrigin.BUILT_IN ? ClassOrigin.MODIFIED : origin,
            computeHash(newBytecode),
            dependencies
        );
    }

    /**
     * Create a new entry with updated dependencies.
     */
    public ClassEntry withDependencies(List<String> newDependencies) {
        return new ClassEntry(name, bytecode, sourceText, ast, origin, contentHash, newDependencies);
    }

    /**
     * Compute content hash from bytecode.
     */
    public static long computeHash(byte[] bytecode) {
        if (bytecode == null) return 0L;
        // Simple FNV-1a hash
        long hash = 0xcbf29ce484222325L;
        for (byte b : bytecode) {
            hash ^= (b & 0xFF);
            hash *= 0x100000001b3L;
        }
        return hash;
    }

    /**
     * Builder for creating ClassEntry instances.
     */
    public static Builder builder(String name) {
        return new Builder(name);
    }

    public static class Builder {
        private final String name;
        private byte[] bytecode;
        private String sourceText;
        private CompilationUnit ast;
        private ClassOrigin origin = ClassOrigin.CREATED;
        private List<String> dependencies = List.of();

        private Builder(String name) {
            this.name = Objects.requireNonNull(name);
        }

        public Builder bytecode(byte[] bytecode) {
            this.bytecode = bytecode;
            return this;
        }

        public Builder sourceText(String sourceText) {
            this.sourceText = sourceText;
            return this;
        }

        public Builder ast(CompilationUnit ast) {
            this.ast = ast;
            return this;
        }

        public Builder origin(ClassOrigin origin) {
            this.origin = origin;
            return this;
        }

        public Builder dependencies(List<String> dependencies) {
            this.dependencies = dependencies;
            return this;
        }

        public ClassEntry build() {
            return new ClassEntry(
                name,
                bytecode,
                sourceText,
                ast,
                origin,
                ClassEntry.computeHash(bytecode),
                dependencies
            );
        }
    }
}
