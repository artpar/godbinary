package com.god.core;

import com.github.javaparser.ast.CompilationUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * Thread-safe implementation of ClassRegistry.
 * Maintains a single source of truth for all class tracking.
 */
public class DefaultClassRegistry implements ClassRegistry {
    private static final Logger log = LoggerFactory.getLogger(DefaultClassRegistry.class);

    private final Map<String, ClassEntry> entries = new ConcurrentHashMap<>();
    private final AtomicLong snapshotCounter = new AtomicLong(0);
    private volatile long aggregateHash = 0L;

    @Override
    public void registerCreated(String name, byte[] bytecode, String source, CompilationUnit ast) {
        Objects.requireNonNull(name, "class name required");

        ClassEntry entry = ClassEntry.builder(name)
            .bytecode(bytecode)
            .sourceText(source)
            .ast(ast)
            .origin(ClassOrigin.CREATED)
            .build();

        entries.put(name, entry);
        updateAggregateHash();
        log.debug("Registered created class: {}", name);
    }

    @Override
    public void registerBuiltIn(String name, byte[] bytecode) {
        Objects.requireNonNull(name, "class name required");

        ClassEntry entry = ClassEntry.builder(name)
            .bytecode(bytecode)
            .origin(ClassOrigin.BUILT_IN)
            .build();

        entries.put(name, entry);
        updateAggregateHash();
        log.trace("Registered built-in class: {}", name);
    }

    @Override
    public void registerModified(String name, byte[] bytecode, String source, CompilationUnit ast) {
        Objects.requireNonNull(name, "class name required");

        ClassEntry existing = entries.get(name);
        ClassOrigin origin = (existing != null && existing.origin() == ClassOrigin.BUILT_IN)
            ? ClassOrigin.MODIFIED
            : (existing != null ? existing.origin() : ClassOrigin.MODIFIED);

        ClassEntry entry = ClassEntry.builder(name)
            .bytecode(bytecode)
            .sourceText(source)
            .ast(ast)
            .origin(origin)
            .dependencies(existing != null ? existing.dependencies() : List.of())
            .build();

        entries.put(name, entry);
        updateAggregateHash();
        log.debug("Registered modified class: {}", name);
    }

    @Override
    public Optional<ClassEntry> get(String name) {
        return Optional.ofNullable(entries.get(name));
    }

    @Override
    public Optional<CompilationUnit> getAST(String name) {
        return get(name).map(ClassEntry::ast);
    }

    @Override
    public Optional<String> getSource(String name) {
        return get(name).map(ClassEntry::sourceText);
    }

    @Override
    public Optional<byte[]> getBytecode(String name) {
        return get(name).map(ClassEntry::bytecode);
    }

    @Override
    public boolean contains(String name) {
        return entries.containsKey(name);
    }

    @Override
    public boolean isCreatedByGod(String name) {
        return get(name)
            .map(e -> e.origin() == ClassOrigin.CREATED)
            .orElse(false);
    }

    @Override
    public boolean isModifiedByGod(String name) {
        return get(name)
            .map(e -> e.origin() == ClassOrigin.MODIFIED)
            .orElse(false);
    }

    @Override
    public RegistrySnapshot snapshot() {
        long id = snapshotCounter.incrementAndGet();

        Map<String, ClassEntry> copy = new HashMap<>(entries);

        List<String> created = copy.values().stream()
            .filter(e -> e.origin() == ClassOrigin.CREATED)
            .map(ClassEntry::name)
            .sorted()
            .collect(Collectors.toList());

        List<String> modified = copy.values().stream()
            .filter(e -> e.origin() == ClassOrigin.MODIFIED)
            .map(ClassEntry::name)
            .sorted()
            .collect(Collectors.toList());

        return RegistrySnapshot.builder()
            .snapshotId(id)
            .aggregateHash(aggregateHash)
            .entries(copy)
            .createdClasses(created)
            .modifiedClasses(modified)
            .build();
    }

    @Override
    public RegistrySnapshot snapshotSince(long previousHash) {
        if (previousHash == aggregateHash) {
            // No changes - return empty delta
            return RegistrySnapshot.builder()
                .snapshotId(snapshotCounter.get())
                .aggregateHash(aggregateHash)
                .entries(Map.of())
                .build();
        }
        // For simplicity, return full snapshot if hash changed
        // A more sophisticated implementation could track per-entry changes
        return snapshot();
    }

    @Override
    public long currentHash() {
        return aggregateHash;
    }

    @Override
    public int size() {
        return entries.size();
    }

    @Override
    public void clear() {
        entries.clear();
        aggregateHash = 0L;
        log.debug("Registry cleared");
    }

    private void updateAggregateHash() {
        // XOR all entry hashes together for simple aggregate
        long hash = 0L;
        for (ClassEntry entry : entries.values()) {
            hash ^= entry.contentHash();
            hash ^= entry.name().hashCode();
        }
        this.aggregateHash = hash;
    }
}
