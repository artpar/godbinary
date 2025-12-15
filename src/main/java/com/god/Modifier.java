package com.god;

import com.god.data.*;
import com.god.data.Proposal.ModificationType;
import com.god.data.Snapshot.Metrics;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.agent.ByteBuddyAgent;
import net.bytebuddy.dynamic.ClassFileLocator;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.dynamic.loading.ClassReloadingStrategy;
import net.bytebuddy.pool.TypePool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.tools.*;
import java.io.*;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;

/**
 * Applies bytecode modifications to running system.
 * Uses ByteBuddy for transformations, Java compiler for source compilation.
 */
public final class Modifier {
    private static final Logger log = LoggerFactory.getLogger(Modifier.class);

    private final Config config;
    private final Set<String> protectedClasses;
    private final Path tempDir;

    // Track created classes so Introspector can see them
    private final Map<String, Class<?>> createdClasses = new LinkedHashMap<>();

    // Store original source code for created classes (so REPLACE_METHOD works)
    private final Map<String, String> classSourceCode = new LinkedHashMap<>();

    // Persistent ClassLoader for all dynamically created classes (so they can reference each other)
    private final DynamicClassLoader dynamicLoader;

    public Modifier(Config config) {
        this.config = config;
        this.protectedClasses = new HashSet<>(config.safety().protected_classes());

        try {
            this.tempDir = Files.createTempDirectory("god-compile");
            log.info("Temp directory: {}", tempDir);
        } catch (IOException e) {
            throw new RuntimeException("Failed to create temp directory", e);
        }

        // Create persistent ClassLoader for dynamic classes
        this.dynamicLoader = new DynamicClassLoader(getClass().getClassLoader());

        // Install ByteBuddy agent if not already
        try {
            ByteBuddyAgent.install();
            log.info("ByteBuddy agent installed");
        } catch (Exception e) {
            log.warn("ByteBuddy agent install failed (may already be installed)", e);
        }
    }

    /**
     * Custom ClassLoader that can define new classes dynamically.
     * Persistent so all created classes can see each other.
     */
    private static class DynamicClassLoader extends ClassLoader {
        DynamicClassLoader(ClassLoader parent) {
            super(parent);
        }

        public Class<?> defineNewClass(String name, byte[] bytecode) {
            return defineClass(name, bytecode, 0, bytecode.length);
        }
    }

    /**
     * Create a Patch from a Proposal.
     */
    public Patch createPatch(Proposal proposal, Snapshot snapshot) throws Exception {
        // Check if target is protected
        if (protectedClasses.contains(proposal.targetClass())) {
            throw new SecurityException("Cannot modify protected class: " + proposal.targetClass());
        }

        return switch (proposal.type()) {
            case ADD_CLASS -> createNewClassPatch(proposal);
            case ADD_METHOD -> createAddMethodPatch(proposal, snapshot);
            case REPLACE_METHOD -> createReplaceMethodPatch(proposal, snapshot);
            case ADD_FIELD -> createAddFieldPatch(proposal, snapshot);
            case DELETE -> createDeletePatch(proposal, snapshot);
        };
    }

    private Patch createNewClassPatch(Proposal proposal) throws Exception {
        // Compile the Java source code
        byte[] bytecode = compileSource(proposal.targetClass(), proposal.code());

        // Store original source for future modifications
        classSourceCode.put(proposal.targetClass(), proposal.code());

        return Patch.forNewClass(
            proposal.targetClass(),
            bytecode,
            "New class: " + proposal.reasoning()
        );
    }

    private Patch createAddMethodPatch(Proposal proposal, Snapshot snapshot) throws Exception {
        // Get existing class bytecode
        Snapshot.ClassInfo existing = snapshot.classes().get(proposal.targetClass());
        if (existing == null) {
            throw new IllegalArgumentException("Class not found: " + proposal.targetClass());
        }

        // Use stored source for created classes, otherwise decompiled source
        String originalSource = classSourceCode.getOrDefault(
            proposal.targetClass(),
            existing.decompiledSource()
        );

        String modifiedSource = addMethodToSource(originalSource, proposal.code());
        byte[] newBytecode = compileSource(proposal.targetClass(), modifiedSource);

        // Update stored source
        classSourceCode.put(proposal.targetClass(), modifiedSource);

        return Patch.forModification(
            proposal.targetClass(),
            existing.bytecode(),
            newBytecode,
            "Add method: " + proposal.reasoning()
        );
    }

    private Patch createReplaceMethodPatch(Proposal proposal, Snapshot snapshot) throws Exception {
        Snapshot.ClassInfo existing = snapshot.classes().get(proposal.targetClass());
        if (existing == null) {
            throw new IllegalArgumentException("Class not found: " + proposal.targetClass());
        }

        // Use stored source for created classes, otherwise decompiled source
        String originalSource = classSourceCode.getOrDefault(
            proposal.targetClass(),
            existing.decompiledSource()
        );

        String modifiedSource = replaceMethodInSource(
            originalSource,
            proposal.targetMethod(),
            proposal.code()
        );
        byte[] newBytecode = compileSource(proposal.targetClass(), modifiedSource);

        // Update stored source
        classSourceCode.put(proposal.targetClass(), modifiedSource);

        return Patch.forModification(
            proposal.targetClass(),
            existing.bytecode(),
            newBytecode,
            "Replace method: " + proposal.reasoning()
        );
    }

    private Patch createAddFieldPatch(Proposal proposal, Snapshot snapshot) throws Exception {
        Snapshot.ClassInfo existing = snapshot.classes().get(proposal.targetClass());
        if (existing == null) {
            throw new IllegalArgumentException("Class not found: " + proposal.targetClass());
        }

        String originalSource = classSourceCode.getOrDefault(
            proposal.targetClass(),
            existing.decompiledSource()
        );

        String modifiedSource = addFieldToSource(originalSource, proposal.code());
        byte[] newBytecode = compileSource(proposal.targetClass(), modifiedSource);

        classSourceCode.put(proposal.targetClass(), modifiedSource);

        return Patch.forModification(
            proposal.targetClass(),
            existing.bytecode(),
            newBytecode,
            "Add field: " + proposal.reasoning()
        );
    }

    private Patch createDeletePatch(Proposal proposal, Snapshot snapshot) throws Exception {
        Snapshot.ClassInfo existing = snapshot.classes().get(proposal.targetClass());
        if (existing == null) {
            throw new IllegalArgumentException("Class not found: " + proposal.targetClass());
        }

        String originalSource = classSourceCode.getOrDefault(
            proposal.targetClass(),
            existing.decompiledSource()
        );

        String modifiedSource = removeFromSource(originalSource, proposal.targetMethod());
        byte[] newBytecode = compileSource(proposal.targetClass(), modifiedSource);

        classSourceCode.put(proposal.targetClass(), modifiedSource);

        return Patch.forModification(
            proposal.targetClass(),
            existing.bytecode(),
            newBytecode,
            "Delete: " + proposal.reasoning()
        );
    }

    /**
     * Compile Java source code to bytecode.
     */
    private byte[] compileSource(String className, String source) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new RuntimeException("No Java compiler available. Run with JDK, not JRE.");
        }

        // Write source to temp file
        String relativePath = className.replace('.', '/') + ".java";
        Path sourceFile = tempDir.resolve(relativePath);
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, source);

        // Compile
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(diagnostics, null, null)) {
            Iterable<? extends JavaFileObject> compilationUnits =
                fileManager.getJavaFileObjects(sourceFile.toFile());

            // Include both system classpath AND temp dir (for previously compiled classes)
            String classpath = System.getProperty("java.class.path") +
                               File.pathSeparator + tempDir.toString();

            List<String> options = List.of(
                "-d", tempDir.toString(),
                "-classpath", classpath,
                "--release", "21"
            );

            JavaCompiler.CompilationTask task = compiler.getTask(
                null, fileManager, diagnostics, options, null, compilationUnits);

            if (!task.call()) {
                StringBuilder errors = new StringBuilder();
                for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
                    errors.append(d.toString()).append("\n");
                }
                throw new RuntimeException("Compilation failed:\n" + errors);
            }
        }

        // Read compiled bytecode
        Path classFile = tempDir.resolve(className.replace('.', '/') + ".class");
        return Files.readAllBytes(classFile);
    }

    /**
     * Test a patch in an isolated sandbox.
     */
    public Outcome testInSandbox(Patch patch) {
        Metrics before = Metrics.capture();
        long start = System.currentTimeMillis();

        try {
            // Create isolated classloader
            URLClassLoader sandboxLoader = new URLClassLoader(
                new URL[]{tempDir.toUri().toURL()},
                getClass().getClassLoader()
            );

            // Load the modified class
            Class<?> loadedClass;
            if (patch.isNewClass()) {
                // Define new class
                loadedClass = defineClass(sandboxLoader, patch.targetClass(), patch.newBytecode());
            } else {
                // Load modified class (will use new bytecode from temp dir)
                loadedClass = sandboxLoader.loadClass(patch.targetClass());
            }

            // Basic verification - class loaded without error
            log.info("Sandbox: loaded {} with {} methods",
                loadedClass.getName(), loadedClass.getDeclaredMethods().length);

            // TODO: Run actual tests if available
            // For now, just verify it loads and has expected structure

            long duration = System.currentTimeMillis() - start;
            return Outcome.success(patch, before, Metrics.capture(), duration);

        } catch (Exception e) {
            long duration = System.currentTimeMillis() - start;
            log.error("Sandbox test failed", e);
            return Outcome.failure(patch, before, e.getMessage(), duration);
        }
    }

    /**
     * Apply a patch to the live system.
     */
    public Outcome applyLive(Patch patch) {
        Metrics before = Metrics.capture();
        long start = System.currentTimeMillis();

        try {
            if (patch.isNewClass()) {
                // Define new class in the main classloader
                defineClassInMainLoader(patch.targetClass(), patch.newBytecode());
            } else {
                // Redefine existing class
                redefineClass(patch.targetClass(), patch.newBytecode());
            }

            long duration = System.currentTimeMillis() - start;
            log.info("Live apply successful for {} in {}ms", patch.targetClass(), duration);
            return Outcome.success(patch, before, Metrics.capture(), duration);

        } catch (Exception e) {
            long duration = System.currentTimeMillis() - start;
            log.error("Live apply failed", e);
            return Outcome.failure(patch, before, e.getMessage(), duration);
        }
    }

    /**
     * Rollback a patch by restoring original bytecode.
     */
    public void rollback(Patch patch) {
        if (patch.originalBytecode() == null) {
            log.warn("Cannot rollback new class: {}", patch.targetClass());
            return;
        }

        try {
            redefineClass(patch.targetClass(), patch.originalBytecode());
            log.info("Rolled back: {}", patch.targetClass());
        } catch (Throwable e) {
            // Catch Throwable to handle both Exception and Error (like ClassFormatError)
            log.error("Rollback failed for {} - class may be in inconsistent state: {}",
                patch.targetClass(), e.getMessage());
        }
    }

    private void redefineClass(String className, byte[] bytecode) throws Exception {
        Instrumentation inst = ByteBuddyAgent.getInstrumentation();

        // Check if this is a created class (in custom classloader)
        Class<?> clazz = createdClasses.get(className);
        if (clazz == null) {
            // Try system classloader
            clazz = Class.forName(className);
        }

        inst.redefineClasses(new ClassDefinition(clazz, bytecode));
    }

    private Class<?> defineClass(ClassLoader loader, String name, byte[] bytecode) throws Exception {
        // Use reflection to access defineClass
        java.lang.reflect.Method defineClass = ClassLoader.class.getDeclaredMethod(
            "defineClass", String.class, byte[].class, int.class, int.class);
        defineClass.setAccessible(true);
        return (Class<?>) defineClass.invoke(loader, name, bytecode, 0, bytecode.length);
    }

    private void defineClassInMainLoader(String name, byte[] bytecode) throws Exception {
        // Find all related class files (nested classes like Foo$Bar, Foo$Baz)
        String classPath = name.replace('.', '/');
        Path classDir = tempDir.resolve(classPath).getParent();
        String baseName = name.substring(name.lastIndexOf('.') + 1);

        List<Path> nestedClasses = new ArrayList<>();
        try (var stream = Files.list(classDir)) {
            stream.filter(p -> {
                String fileName = p.getFileName().toString();
                return fileName.startsWith(baseName + "$") && fileName.endsWith(".class");
            }).forEach(nestedClasses::add);
        }

        // Sort so that deeper nested classes come first (Foo$Bar$Baz before Foo$Bar)
        nestedClasses.sort((a, b) -> {
            long countA = a.getFileName().toString().chars().filter(c -> c == '$').count();
            long countB = b.getFileName().toString().chars().filter(c -> c == '$').count();
            return Long.compare(countB, countA);
        });

        // Load nested classes first using the persistent dynamicLoader
        String packageName = name.substring(0, name.lastIndexOf('.'));
        for (Path nestedPath : nestedClasses) {
            String nestedFileName = nestedPath.getFileName().toString();
            String nestedClassName = packageName + "." + nestedFileName.replace(".class", "");
            byte[] nestedBytecode = Files.readAllBytes(nestedPath);
            Class<?> nested = dynamicLoader.defineNewClass(nestedClassName, nestedBytecode);
            log.debug("Defined nested class: {}", nested.getName());
        }

        // Now load the main class using the same persistent dynamicLoader
        Class<?> newClass = dynamicLoader.defineNewClass(name, bytecode);
        log.info("Defined new class: {} with {} methods", newClass.getName(), newClass.getDeclaredMethods().length);

        // Store reference so Introspector can see it
        createdClasses.put(name, newClass);
    }

    /**
     * Get a created class by name.
     */
    public Class<?> getCreatedClass(String name) {
        return createdClasses.get(name);
    }

    /**
     * Get all created classes.
     */
    public Map<String, Class<?>> getCreatedClasses() {
        return new LinkedHashMap<>(createdClasses);
    }

    /**
     * Get stored source code for a class (used for modifications).
     */
    public String getSourceCode(String className) {
        return classSourceCode.get(className);
    }

    /**
     * Check if we have stored source for a class.
     */
    public boolean hasSourceCode(String className) {
        return classSourceCode.containsKey(className);
    }

    // Source manipulation helpers (simplified - real impl would use JavaParser)
    private String addMethodToSource(String source, String methodCode) {
        // Find last } and insert before it
        int lastBrace = source.lastIndexOf('}');
        return source.substring(0, lastBrace) + "\n    " + methodCode + "\n" + source.substring(lastBrace);
    }

    private String replaceMethodInSource(String source, String methodName, String newMethod) {
        // Find method by name and replace it
        // Pattern: (modifiers) returnType methodName(params) { ... }

        // Find method start - look for method signature
        String methodPattern = "\\b" + methodName + "\\s*\\(";
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(methodPattern);
        java.util.regex.Matcher matcher = pattern.matcher(source);

        if (!matcher.find()) {
            log.warn("Method {} not found, appending instead", methodName);
            return addMethodToSource(source, newMethod);
        }

        // Find the start of the method declaration (go back to find modifiers/return type)
        int methodCallStart = matcher.start();
        int methodStart = methodCallStart;

        // Walk backwards to find start of line (method declaration start)
        while (methodStart > 0 && source.charAt(methodStart - 1) != '\n') {
            methodStart--;
        }

        // Find matching closing brace for method body
        int braceStart = source.indexOf('{', methodCallStart);
        if (braceStart == -1) {
            log.warn("No opening brace found for method {}", methodName);
            return addMethodToSource(source, newMethod);
        }

        int braceCount = 1;
        int pos = braceStart + 1;
        while (pos < source.length() && braceCount > 0) {
            char c = source.charAt(pos);
            if (c == '{') braceCount++;
            else if (c == '}') braceCount--;
            pos++;
        }

        if (braceCount != 0) {
            log.warn("Unbalanced braces for method {}", methodName);
            return addMethodToSource(source, newMethod);
        }

        int methodEnd = pos;

        // Replace the method
        String before = source.substring(0, methodStart);
        String after = source.substring(methodEnd);

        // Preserve indentation
        String indent = "    ";
        String result = before + indent + newMethod + "\n" + after;

        log.info("Replaced method {} (chars {}-{})", methodName, methodStart, methodEnd);
        return result;
    }

    private String addFieldToSource(String source, String fieldCode) {
        // Find first { and insert after it
        int firstBrace = source.indexOf('{');
        return source.substring(0, firstBrace + 1) + "\n    " + fieldCode + "\n" + source.substring(firstBrace + 1);
    }

    private String removeFromSource(String source, String target) {
        // Simplified: comment out the target
        return source.replace(target, "/* REMOVED: " + target + " */");
    }
}
