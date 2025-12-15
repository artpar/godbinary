package com.god.introspect;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry for tracking object instances created by the agent.
 * Manages instance lifecycle with UUID-based identification.
 * Supports optional max instance limit with LRU eviction.
 */
public class InstanceRegistry {

    private final Map<String, ManagedInstance> instances = new ConcurrentHashMap<>();
    private final int maxInstances;

    private record ManagedInstance(
        Object instance,
        String className,
        Instant createdAt
    ) {}

    /**
     * Create an unlimited registry.
     */
    public InstanceRegistry() {
        this(0); // 0 = unlimited
    }

    /**
     * Create a registry with a max instances limit.
     * When limit is reached, oldest instance is evicted.
     * @param maxInstances max number of instances (0 = unlimited)
     */
    public InstanceRegistry(int maxInstances) {
        this.maxInstances = maxInstances;
    }

    /**
     * Register an instance and return its ID.
     * If max instances limit is reached, evicts the oldest instance.
     */
    public String register(Object instance) {
        if (instance == null) {
            throw new IllegalArgumentException("Cannot register null instance");
        }

        // Evict oldest if at limit
        if (maxInstances > 0 && instances.size() >= maxInstances) {
            evictOldest();
        }

        String id = generateId();
        instances.put(id, new ManagedInstance(
            instance,
            instance.getClass().getName(),
            Instant.now()
        ));
        return id;
    }

    /**
     * Remove instances older than the specified duration.
     * @return number of instances removed
     */
    public int cleanupOlderThan(Duration maxAge) {
        Instant cutoff = Instant.now().minus(maxAge);
        List<String> toRemove = instances.entrySet().stream()
            .filter(e -> e.getValue().createdAt.isBefore(cutoff))
            .map(Map.Entry::getKey)
            .toList();

        for (String id : toRemove) {
            destroy(id);
        }
        return toRemove.size();
    }

    private void evictOldest() {
        instances.entrySet().stream()
            .min(Comparator.comparing(e -> e.getValue().createdAt))
            .map(Map.Entry::getKey)
            .ifPresent(this::destroy);
    }

    /**
     * Get an instance by ID.
     * @throws IllegalArgumentException if not found
     */
    public Object get(String id) {
        ManagedInstance managed = instances.get(id);
        if (managed == null) {
            throw new IllegalArgumentException("Instance not found: " + id);
        }
        return managed.instance;
    }

    /**
     * Get an instance by ID, or null if not found.
     */
    public Object getOrNull(String id) {
        ManagedInstance managed = instances.get(id);
        return managed != null ? managed.instance : null;
    }

    /**
     * Check if an instance exists.
     */
    public boolean exists(String id) {
        return instances.containsKey(id);
    }

    /**
     * Destroy an instance by ID.
     * @return true if instance was removed
     */
    public boolean destroy(String id) {
        ManagedInstance removed = instances.remove(id);
        if (removed != null && removed.instance instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception e) {
                // Log but don't fail
            }
        }
        return removed != null;
    }

    /**
     * Get info about all managed instances.
     */
    public List<InstanceInfo> listAll() {
        return instances.entrySet().stream()
            .map(e -> new InstanceInfo(e.getKey(), e.getValue().className, e.getValue().createdAt))
            .sorted(Comparator.comparing(InstanceInfo::createdAt))
            .toList();
    }

    /**
     * Get info about a specific instance.
     */
    public InstanceInfo getInfo(String id) {
        ManagedInstance managed = instances.get(id);
        if (managed == null) {
            return null;
        }
        return new InstanceInfo(id, managed.className, managed.createdAt);
    }

    /**
     * Get the class of an instance.
     */
    public Class<?> getClass(String id) {
        ManagedInstance managed = instances.get(id);
        if (managed == null) {
            throw new IllegalArgumentException("Instance not found: " + id);
        }
        return managed.instance.getClass();
    }

    /**
     * Get count of managed instances.
     */
    public int size() {
        return instances.size();
    }

    /**
     * Clear all instances.
     */
    public void clear() {
        for (String id : new ArrayList<>(instances.keySet())) {
            destroy(id);
        }
    }

    private String generateId() {
        return "inst_" + UUID.randomUUID().toString().substring(0, 8);
    }
}
