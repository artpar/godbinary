package com.god;

import com.god.data.*;
import com.god.data.Snapshot.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;

/**
 * Captures system state as a Snapshot.
 * Reads bytecode, decompiles source, collects metrics.
 */
public final class Introspector {
    private static final Logger log = LoggerFactory.getLogger(Introspector.class);
    private static final String GOD_PACKAGE = "com.god";

    // Classes created by the system (not built-in) - stores actual Class objects
    private final Map<String, Class<?>> createdClasses = new LinkedHashMap<>();

    public Snapshot capture(List<Outcome> recentOutcomes) {
        Map<String, ClassInfo> classes = new LinkedHashMap<>();
        List<String> capabilities = new ArrayList<>();
        List<Goal> goals = new ArrayList<>();

        // Introspect our own classes
        for (Class<?> clazz : getLoadedGodClasses()) {
            ClassInfo info = introspectClass(clazz);
            if (info != null) {
                classes.put(clazz.getName(), info);

                // Extract capabilities (public methods that aren't infrastructure)
                for (MethodSig method : info.methods()) {
                    if (method.isModifiable() && isCapability(clazz, method)) {
                        capabilities.add(clazz.getSimpleName() + "." + method.name() + "()");
                    }
                }
            }
        }

        // TODO: Load persisted goals
        // For now, goals come from Cortex creating them

        return new Snapshot(
            classes,
            capabilities,
            goals,
            Metrics.capture(),
            recentOutcomes
        );
    }

    private ClassInfo introspectClass(Class<?> clazz) {
        try {
            byte[] bytecode = readBytecode(clazz);
            String source = decompile(clazz, bytecode);
            List<MethodSig> methods = extractMethods(clazz);
            List<String> dependencies = extractDependencies(clazz);

            return new ClassInfo(
                clazz.getName(),
                bytecode,
                source,
                methods,
                dependencies
            );
        } catch (Exception e) {
            log.warn("Failed to introspect class: {}", clazz.getName(), e);
            return null;
        }
    }

    private byte[] readBytecode(Class<?> clazz) throws IOException {
        String resourcePath = clazz.getName().replace('.', '/') + ".class";
        try (InputStream is = clazz.getClassLoader().getResourceAsStream(resourcePath)) {
            if (is == null) {
                log.debug("No bytecode resource for: {}", clazz.getName());
                return new byte[0];
            }
            return is.readAllBytes();
        }
    }

    private String decompile(Class<?> clazz, byte[] bytecode) {
        // First try to read actual source file
        String sourcePath = "src/main/java/" + clazz.getName().replace('.', '/') + ".java";
        try {
            java.nio.file.Path path = java.nio.file.Path.of(sourcePath);
            if (java.nio.file.Files.exists(path)) {
                return java.nio.file.Files.readString(path);
            }
        } catch (Exception e) {
            log.debug("Could not read source file: {}", sourcePath);
        }

        // Fall back to generating a compilable stub (methods with empty bodies)
        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(clazz.getPackageName()).append(";\n\n");
        sb.append("// Auto-generated stub for ").append(clazz.getName()).append("\n");
        sb.append("public class ").append(clazz.getSimpleName()).append(" {\n");

        for (Method m : clazz.getDeclaredMethods()) {
            int mods = m.getModifiers();
            sb.append("    ");
            if (java.lang.reflect.Modifier.isPublic(mods)) sb.append("public ");
            if (java.lang.reflect.Modifier.isPrivate(mods)) sb.append("private ");
            if (java.lang.reflect.Modifier.isProtected(mods)) sb.append("protected ");
            if (java.lang.reflect.Modifier.isStatic(mods)) sb.append("static ");
            if (java.lang.reflect.Modifier.isFinal(mods)) sb.append("final ");
            sb.append(m.getReturnType().getSimpleName()).append(" ");
            sb.append(m.getName()).append("(");

            Class<?>[] params = m.getParameterTypes();
            for (int i = 0; i < params.length; i++) {
                if (i > 0) sb.append(", ");
                sb.append(params[i].getSimpleName()).append(" arg").append(i);
            }
            sb.append(") {\n");

            // Generate return statement
            Class<?> returnType = m.getReturnType();
            if (returnType == void.class) {
                sb.append("        // stub\n");
            } else if (returnType.isPrimitive()) {
                if (returnType == boolean.class) sb.append("        return false;\n");
                else sb.append("        return 0;\n");
            } else {
                sb.append("        return null;\n");
            }
            sb.append("    }\n\n");
        }

        sb.append("}\n");
        return sb.toString();
    }

    private List<MethodSig> extractMethods(Class<?> clazz) {
        List<MethodSig> methods = new ArrayList<>();
        for (Method m : clazz.getDeclaredMethods()) {
            boolean modifiable = !java.lang.reflect.Modifier.isNative(m.getModifiers())
                && !java.lang.reflect.Modifier.isAbstract(m.getModifiers());

            methods.add(new MethodSig(
                m.getName(),
                getMethodDescriptor(m),
                modifiable
            ));
        }
        return methods;
    }

    private String getMethodDescriptor(Method m) {
        StringBuilder sb = new StringBuilder("(");
        for (Class<?> param : m.getParameterTypes()) {
            sb.append(getTypeDescriptor(param));
        }
        sb.append(")").append(getTypeDescriptor(m.getReturnType()));
        return sb.toString();
    }

    private String getTypeDescriptor(Class<?> type) {
        if (type == void.class) return "V";
        if (type == boolean.class) return "Z";
        if (type == byte.class) return "B";
        if (type == char.class) return "C";
        if (type == short.class) return "S";
        if (type == int.class) return "I";
        if (type == long.class) return "J";
        if (type == float.class) return "F";
        if (type == double.class) return "D";
        if (type.isArray()) return "[" + getTypeDescriptor(type.getComponentType());
        return "L" + type.getName().replace('.', '/') + ";";
    }

    private List<String> extractDependencies(Class<?> clazz) {
        Set<String> deps = new HashSet<>();

        // Superclass
        if (clazz.getSuperclass() != null && clazz.getSuperclass() != Object.class) {
            deps.add(clazz.getSuperclass().getName());
        }

        // Interfaces
        for (Class<?> iface : clazz.getInterfaces()) {
            deps.add(iface.getName());
        }

        // Field types
        for (var field : clazz.getDeclaredFields()) {
            Class<?> type = field.getType();
            if (!type.isPrimitive() && !type.getName().startsWith("java.")) {
                deps.add(type.getName());
            }
        }

        // Method return/param types
        for (Method m : clazz.getDeclaredMethods()) {
            addNonPrimitiveDep(deps, m.getReturnType());
            for (Class<?> param : m.getParameterTypes()) {
                addNonPrimitiveDep(deps, param);
            }
        }

        return new ArrayList<>(deps);
    }

    private void addNonPrimitiveDep(Set<String> deps, Class<?> type) {
        if (!type.isPrimitive() && !type.getName().startsWith("java.")) {
            deps.add(type.getName());
        }
    }

    private List<Class<?>> getLoadedGodClasses() {
        List<Class<?>> result = new ArrayList<>();

        // Get classes from our package
        try {
            // Core classes we know about
            result.add(GodBinary.class);
            result.add(GodRuntime.class);
            result.add(Config.class);
            result.add(Introspector.class);
            result.add(Cortex.class);
            result.add(Modifier.class);
            result.add(Memory.class);
            result.add(Store.class);

            // Data classes
            result.add(Snapshot.class);
            result.add(Proposal.class);
            result.add(Patch.class);
            result.add(Outcome.class);

            // Add any dynamically created classes (stored directly as Class<?> objects)
            result.addAll(createdClasses.values());
        } catch (Exception e) {
            log.error("Error loading God classes", e);
        }

        return result;
    }

    private boolean isCapability(Class<?> clazz, MethodSig method) {
        // A capability is a public method on a non-infrastructure class
        // that does something useful (not a getter/setter/toString etc)
        String name = method.name();
        return !name.startsWith("get")
            && !name.startsWith("set")
            && !name.startsWith("is")
            && !name.equals("toString")
            && !name.equals("hashCode")
            && !name.equals("equals")
            && !name.equals("main")
            && createdClasses.containsKey(clazz.getName());
    }

    /**
     * Register a newly created class for future introspection.
     */
    public void registerCreatedClass(String className, Class<?> clazz) {
        createdClasses.put(className, clazz);
        log.info("Registered created class: {} ({} methods)", className, clazz.getDeclaredMethods().length);
    }

    /**
     * Get the number of dynamically created classes.
     */
    public int getCreatedClassCount() {
        return createdClasses.size();
    }
}
