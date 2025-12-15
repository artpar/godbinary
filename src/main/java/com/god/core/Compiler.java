package com.god.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.tools.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Compiles Java source code to bytecode.
 * Focused component extracted from old Modifier.
 */
public class Compiler {
    private static final Logger log = LoggerFactory.getLogger(Compiler.class);

    private final Path outputDir;
    private final String javaRelease;

    /**
     * Create a compiler with a specific output directory.
     */
    public Compiler(Path outputDir) {
        this(outputDir, "21");
    }

    /**
     * Create a compiler with specific output directory and Java release.
     */
    public Compiler(Path outputDir, String javaRelease) {
        this.outputDir = outputDir;
        this.javaRelease = javaRelease;

        try {
            Files.createDirectories(outputDir);
        } catch (IOException e) {
            throw new RuntimeException("Failed to create output directory: " + outputDir, e);
        }
    }

    /**
     * Create a compiler with a temporary output directory.
     */
    public static Compiler createWithTempDir() {
        try {
            Path tempDir = Files.createTempDirectory("god-compile");
            log.info("Compiler temp directory: {}", tempDir);
            return new Compiler(tempDir);
        } catch (IOException e) {
            throw new RuntimeException("Failed to create temp directory", e);
        }
    }

    /**
     * Compile Java source code to bytecode.
     *
     * @param className fully qualified class name (e.g., "com.example.MyClass")
     * @param source    the Java source code
     * @return compilation result with bytecode or errors
     */
    public CompileResult compile(String className, String source) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            return CompileResult.failure(className, "No Java compiler available. Run with JDK, not JRE.");
        }

        try {
            // Write source to file
            String relativePath = className.replace('.', '/') + ".java";
            Path sourceFile = outputDir.resolve(relativePath);
            Files.createDirectories(sourceFile.getParent());
            Files.writeString(sourceFile, source);

            // Compile
            DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
            try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(diagnostics, null, null)) {
                Iterable<? extends JavaFileObject> compilationUnits =
                    fileManager.getJavaFileObjects(sourceFile.toFile());

                // Include system classpath AND output dir (for previously compiled classes)
                String classpath = System.getProperty("java.class.path") +
                                   File.pathSeparator + outputDir.toString();

                List<String> options = List.of(
                    "-d", outputDir.toString(),
                    "-classpath", classpath,
                    "--release", javaRelease
                );

                JavaCompiler.CompilationTask task = compiler.getTask(
                    null, fileManager, diagnostics, options, null, compilationUnits);

                boolean success = task.call();

                // Collect errors and warnings
                List<String> errors = new ArrayList<>();
                List<String> warnings = new ArrayList<>();

                for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
                    String message = formatDiagnostic(d);
                    if (d.getKind() == Diagnostic.Kind.ERROR) {
                        errors.add(message);
                    } else if (d.getKind() == Diagnostic.Kind.WARNING ||
                               d.getKind() == Diagnostic.Kind.MANDATORY_WARNING) {
                        warnings.add(message);
                    }
                }

                if (!success) {
                    log.warn("Compilation failed for {}: {}", className, errors);
                    return CompileResult.failure(className, errors);
                }

                // Read compiled bytecode
                Path classFile = outputDir.resolve(className.replace('.', '/') + ".class");
                byte[] bytecode = Files.readAllBytes(classFile);

                log.debug("Compiled {} ({} bytes)", className, bytecode.length);

                if (!warnings.isEmpty()) {
                    return CompileResult.successWithWarnings(className, bytecode, warnings);
                }
                return CompileResult.success(className, bytecode);
            }

        } catch (IOException e) {
            log.error("IO error during compilation of {}", className, e);
            return CompileResult.failure(className, "IO error: " + e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error during compilation of {}", className, e);
            return CompileResult.failure(className, "Compilation error: " + e.getMessage());
        }
    }

    /**
     * Get the output directory where compiled classes are stored.
     */
    public Path getOutputDir() {
        return outputDir;
    }

    /**
     * Get path to a compiled class file.
     */
    public Path getClassFile(String className) {
        return outputDir.resolve(className.replace('.', '/') + ".class");
    }

    /**
     * Check if a class file exists.
     */
    public boolean hasClassFile(String className) {
        return Files.exists(getClassFile(className));
    }

    /**
     * Read bytecode for a previously compiled class.
     */
    public byte[] readBytecode(String className) throws IOException {
        return Files.readAllBytes(getClassFile(className));
    }

    /**
     * Find all nested class files for a given class.
     * Returns paths to files like ClassName$Inner.class, ClassName$Inner$Nested.class
     */
    public List<Path> findNestedClasses(String className) throws IOException {
        String classPath = className.replace('.', '/');
        Path classDir = outputDir.resolve(classPath).getParent();
        String baseName = className.substring(className.lastIndexOf('.') + 1);

        if (!Files.exists(classDir)) {
            return List.of();
        }

        List<Path> nested = new ArrayList<>();
        try (var stream = Files.list(classDir)) {
            stream.filter(p -> {
                String fileName = p.getFileName().toString();
                return fileName.startsWith(baseName + "$") && fileName.endsWith(".class");
            }).forEach(nested::add);
        }

        // Sort so deeper nested classes come first
        nested.sort((a, b) -> {
            long countA = a.getFileName().toString().chars().filter(c -> c == '$').count();
            long countB = b.getFileName().toString().chars().filter(c -> c == '$').count();
            return Long.compare(countB, countA);
        });

        return nested;
    }

    private String formatDiagnostic(Diagnostic<? extends JavaFileObject> d) {
        StringBuilder sb = new StringBuilder();
        sb.append(d.getKind()).append(": ");
        if (d.getSource() != null) {
            sb.append(d.getSource().getName());
            if (d.getLineNumber() > 0) {
                sb.append(":").append(d.getLineNumber());
            }
            sb.append(": ");
        }
        sb.append(d.getMessage(null));
        return sb.toString();
    }
}
