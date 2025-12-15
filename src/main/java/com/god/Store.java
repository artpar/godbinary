package com.god;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.god.data.Patch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Persists patches and maintains version history.
 * Enables rollback and restart from persisted state.
 */
public final class Store {
    private static final Logger log = LoggerFactory.getLogger(Store.class);

    private final Path dataDir;
    private final Path modificationsDir;
    private final Path logsDir;
    private final ObjectMapper objectMapper;

    public Store() {
        this.dataDir = Path.of("data");
        this.modificationsDir = dataDir.resolve("modifications");
        this.logsDir = dataDir.resolve("logs");
        this.objectMapper = new ObjectMapper();

        try {
            Files.createDirectories(modificationsDir);
            Files.createDirectories(logsDir);
        } catch (IOException e) {
            log.error("Failed to create data directories", e);
        }
    }

    /**
     * Save a patch to disk.
     */
    public void savePatch(Patch patch) {
        try {
            // Create directory for class
            String classDir = patch.targetClass().replace('.', '/');
            Path classPath = modificationsDir.resolve(classDir);
            Files.createDirectories(classPath);

            // Find next version number
            int version = getNextVersion(classPath);

            // Save bytecode
            Path bytecodeFile = classPath.resolve("v" + version + ".class");
            Files.write(bytecodeFile, patch.newBytecode());

            // Save metadata
            PatchMetadata meta = new PatchMetadata(
                version,
                patch.timestamp(),
                patch.description(),
                patch.isNewClass()
            );
            Path metaFile = classPath.resolve("v" + version + ".json");
            objectMapper.writeValue(metaFile.toFile(), meta);

            // Also save original if this is a modification
            if (patch.originalBytecode() != null && version == 1) {
                Path originalFile = classPath.resolve("v0.class");
                Files.write(originalFile, patch.originalBytecode());
            }

            log.info("Saved patch v{} for {}", version, patch.targetClass());

            // Append to log
            appendToLog(patch);

        } catch (IOException e) {
            log.error("Failed to save patch", e);
        }
    }

    private int getNextVersion(Path classPath) throws IOException {
        int max = 0;
        try (var stream = Files.list(classPath)) {
            for (Path file : stream.toList()) {
                String name = file.getFileName().toString();
                if (name.startsWith("v") && name.endsWith(".class")) {
                    int v = Integer.parseInt(name.substring(1, name.length() - 6));
                    max = Math.max(max, v);
                }
            }
        }
        return max + 1;
    }

    /**
     * Load the latest version of a class.
     */
    public Optional<Patch> loadLatest(String className) {
        try {
            String classDir = className.replace('.', '/');
            Path classPath = modificationsDir.resolve(classDir);

            if (!Files.exists(classPath)) {
                return Optional.empty();
            }

            int latestVersion = getNextVersion(classPath) - 1;
            if (latestVersion < 1) {
                return Optional.empty();
            }

            return loadVersion(className, latestVersion);

        } catch (IOException e) {
            log.error("Failed to load latest for {}", className, e);
            return Optional.empty();
        }
    }

    /**
     * Load a specific version of a class.
     */
    public Optional<Patch> loadVersion(String className, int version) {
        try {
            String classDir = className.replace('.', '/');
            Path classPath = modificationsDir.resolve(classDir);

            Path bytecodeFile = classPath.resolve("v" + version + ".class");
            Path metaFile = classPath.resolve("v" + version + ".json");

            if (!Files.exists(bytecodeFile)) {
                return Optional.empty();
            }

            byte[] bytecode = Files.readAllBytes(bytecodeFile);

            // Load original if available
            byte[] original = null;
            Path originalFile = classPath.resolve("v0.class");
            if (Files.exists(originalFile)) {
                original = Files.readAllBytes(originalFile);
            }

            // Load metadata
            String description = "Loaded from disk";
            long timestamp = System.currentTimeMillis();
            if (Files.exists(metaFile)) {
                PatchMetadata meta = objectMapper.readValue(metaFile.toFile(), PatchMetadata.class);
                description = meta.description();
                timestamp = meta.timestamp();
            }

            return Optional.of(new Patch(className, original, bytecode, description, timestamp));

        } catch (IOException e) {
            log.error("Failed to load version {} for {}", version, className, e);
            return Optional.empty();
        }
    }

    /**
     * Get version history for a class.
     */
    public List<Patch> history(String className) {
        List<Patch> patches = new ArrayList<>();
        try {
            String classDir = className.replace('.', '/');
            Path classPath = modificationsDir.resolve(classDir);

            if (!Files.exists(classPath)) {
                return patches;
            }

            int latestVersion = getNextVersion(classPath) - 1;
            for (int v = 1; v <= latestVersion; v++) {
                loadVersion(className, v).ifPresent(patches::add);
            }

        } catch (IOException e) {
            log.error("Failed to get history for {}", className, e);
        }
        return patches;
    }

    /**
     * List all modified classes.
     */
    public List<String> listModifiedClasses() {
        List<String> classes = new ArrayList<>();
        try {
            if (!Files.exists(modificationsDir)) {
                return classes;
            }

            Files.walk(modificationsDir)
                .filter(p -> p.toString().endsWith(".class"))
                .forEach(p -> {
                    String relative = modificationsDir.relativize(p).toString();
                    String className = relative
                        .replace(File.separatorChar, '.')
                        .replaceAll("\\.v\\d+\\.class$", "");
                    if (!classes.contains(className)) {
                        classes.add(className);
                    }
                });

        } catch (IOException e) {
            log.error("Failed to list modified classes", e);
        }
        return classes;
    }

    private void appendToLog(Patch patch) {
        try {
            Path logFile = logsDir.resolve("modifications.jsonl");
            LogEntry entry = new LogEntry(
                System.currentTimeMillis(),
                patch.targetClass(),
                patch.description(),
                patch.isNewClass() ? "NEW" : "MODIFY"
            );
            String json = objectMapper.writeValueAsString(entry);

            Files.writeString(logFile, json + "\n",
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);

        } catch (IOException e) {
            log.error("Failed to write log", e);
        }
    }

    /**
     * Flush any pending writes.
     */
    public void flush() {
        // Currently all writes are synchronous
        log.info("Store flushed");
    }

    record PatchMetadata(int version, long timestamp, String description, boolean isNew) {}
    record LogEntry(long timestamp, String className, String description, String type) {}
}
