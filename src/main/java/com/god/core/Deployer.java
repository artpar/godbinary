package com.god.core;

import net.bytebuddy.agent.ByteBuddyAgent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Deploys compiled classes to the JVM.
 * Handles defining new classes, redefining existing classes, and sandbox testing.
 */
public class Deployer {
    private static final Logger log = LoggerFactory.getLogger(Deployer.class);

    private final Compiler compiler;
    private final DynamicClassLoader dynamicLoader;
    private final Map<String, Class<?>> deployedClasses = new ConcurrentHashMap<>();
    private final Map<String, byte[]> originalBytecode = new ConcurrentHashMap<>();

    /**
     * Custom ClassLoader for dynamically defined classes.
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

    public Deployer(Compiler compiler) {
        this.compiler = compiler;
        this.dynamicLoader = new DynamicClassLoader(getClass().getClassLoader());
        installByteBuddyAgent();
    }

    private void installByteBuddyAgent() {
        try {
            ByteBuddyAgent.install();
            log.info("ByteBuddy agent installed");
        } catch (Exception e) {
            log.warn("ByteBuddy agent install failed (may already be installed): {}", e.getMessage());
        }
    }

    /**
     * Define a new class in the runtime.
     *
     * @param className fully qualified class name
     * @param bytecode  compiled bytecode
     * @return deployment result
     */
    public DeployResult defineClass(String className, byte[] bytecode) {
        try {
            // Load any nested classes first
            loadNestedClasses(className);

            // Define the main class
            Class<?> clazz = dynamicLoader.defineNewClass(className, bytecode);
            deployedClasses.put(className, clazz);

            log.info("Defined new class: {} with {} methods",
                clazz.getName(), clazz.getDeclaredMethods().length);

            return DeployResult.success(className, clazz);

        } catch (Throwable e) {
            log.error("Failed to define class: {}", className, e);
            return DeployResult.failure(className, e);
        }
    }

    /**
     * Redefine an existing class with new bytecode.
     *
     * @param className fully qualified class name
     * @param bytecode  new bytecode
     * @return deployment result
     */
    public DeployResult redefineClass(String className, byte[] bytecode) {
        try {
            Instrumentation inst = ByteBuddyAgent.getInstrumentation();

            // Find the class to redefine
            Class<?> clazz = findClass(className);
            if (clazz == null) {
                return DeployResult.failure(className, "Class not found: " + className);
            }

            // Store original bytecode for rollback if not already stored
            if (!originalBytecode.containsKey(className)) {
                // Note: Can't easily get original bytecode, so store first redefinition
                originalBytecode.put(className, bytecode);
            }

            // Redefine the class
            inst.redefineClasses(new ClassDefinition(clazz, bytecode));

            log.info("Redefined class: {}", className);
            return DeployResult.success(className, clazz);

        } catch (Exception e) {
            log.error("Failed to redefine class: {}", className, e);
            return DeployResult.failure(className, e);
        }
    }

    /**
     * Test a class in an isolated sandbox classloader.
     *
     * @param className fully qualified class name
     * @param bytecode  bytecode to test
     * @return sandbox test result
     */
    public SandboxResult testInSandbox(String className, byte[] bytecode) {
        long start = System.currentTimeMillis();

        try {
            // Create isolated classloader
            URLClassLoader sandboxLoader = new URLClassLoader(
                new URL[]{compiler.getOutputDir().toUri().toURL()},
                getClass().getClassLoader()
            );

            // Write bytecode to temp location for loading
            Path classFile = compiler.getClassFile(className);
            Files.createDirectories(classFile.getParent());
            Files.write(classFile, bytecode);

            // Load the class
            Class<?> loadedClass = sandboxLoader.loadClass(className);

            long duration = System.currentTimeMillis() - start;
            log.info("Sandbox: loaded {} with {} methods in {}ms",
                loadedClass.getName(), loadedClass.getDeclaredMethods().length, duration);

            return SandboxResult.success(className, loadedClass, duration);

        } catch (Throwable e) {
            long duration = System.currentTimeMillis() - start;
            log.error("Sandbox test failed for {}", className, e);
            return SandboxResult.failure(className, e, duration);
        }
    }

    /**
     * Rollback a class to its original bytecode.
     *
     * @param className fully qualified class name
     * @return true if rollback succeeded
     */
    public boolean rollback(String className) {
        byte[] original = originalBytecode.get(className);
        if (original == null) {
            log.warn("No original bytecode stored for rollback: {}", className);
            return false;
        }

        try {
            Instrumentation inst = ByteBuddyAgent.getInstrumentation();
            Class<?> clazz = findClass(className);
            if (clazz == null) {
                log.warn("Cannot rollback - class not found: {}", className);
                return false;
            }

            inst.redefineClasses(new ClassDefinition(clazz, original));
            log.info("Rolled back: {}", className);
            return true;

        } catch (Throwable e) {
            log.error("Rollback failed for {} - class may be in inconsistent state: {}",
                className, e.getMessage());
            return false;
        }
    }

    /**
     * Get a deployed class by name.
     */
    public Class<?> getDeployedClass(String name) {
        return deployedClasses.get(name);
    }

    /**
     * Get all deployed classes.
     */
    public Map<String, Class<?>> getDeployedClasses() {
        return Collections.unmodifiableMap(deployedClasses);
    }

    /**
     * Check if a class has been deployed.
     */
    public boolean isDeployed(String className) {
        return deployedClasses.containsKey(className);
    }

    /**
     * Get count of deployed classes.
     */
    public int deployedCount() {
        return deployedClasses.size();
    }

    /**
     * Get the classloader used for dynamically deployed classes.
     * This classloader must be used to access deployed classes via Class.forName().
     */
    public ClassLoader getClassLoader() {
        return dynamicLoader;
    }

    private Class<?> findClass(String className) {
        // First check deployed classes
        Class<?> clazz = deployedClasses.get(className);
        if (clazz != null) {
            return clazz;
        }

        // Try system classloader
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    private void loadNestedClasses(String className) throws IOException {
        List<Path> nestedPaths = compiler.findNestedClasses(className);
        String packageName = className.contains(".")
            ? className.substring(0, className.lastIndexOf('.'))
            : "";

        for (Path nestedPath : nestedPaths) {
            String nestedFileName = nestedPath.getFileName().toString();
            String nestedClassName = packageName.isEmpty()
                ? nestedFileName.replace(".class", "")
                : packageName + "." + nestedFileName.replace(".class", "");

            if (!deployedClasses.containsKey(nestedClassName)) {
                byte[] nestedBytecode = Files.readAllBytes(nestedPath);
                Class<?> nested = dynamicLoader.defineNewClass(nestedClassName, nestedBytecode);
                deployedClasses.put(nestedClassName, nested);
                log.debug("Defined nested class: {}", nested.getName());
            }
        }
    }
}
