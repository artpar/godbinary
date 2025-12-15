package com.god.introspect;

import java.lang.reflect.*;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Main introspection service combining package and instance management.
 * Provides reflective access to registered packages for the agent.
 */
public class Introspector {

    private final PackageRegistry packages;
    private final InstanceRegistry instances;
    private final Map<String, Class<?>> deployedClasses = new HashMap<>();
    private ClassLoader classLoader;

    public Introspector() {
        this(new PackageRegistry(), new InstanceRegistry());
    }

    public Introspector(PackageRegistry packages, InstanceRegistry instances) {
        this.packages = packages;
        this.instances = instances;
        this.classLoader = getClass().getClassLoader();
    }

    /**
     * Set the classloader to use for loading classes.
     * This should be set to the Deployer's classloader to access dynamically deployed classes.
     */
    public void setClassLoader(ClassLoader classLoader) {
        this.classLoader = classLoader;
        this.packages.setClassLoader(classLoader);
    }

    /**
     * Get the current classloader.
     */
    public ClassLoader getClassLoader() {
        return classLoader;
    }

    /**
     * Register a dynamically deployed class so it appears in class listings.
     * This should be called after deploying a class via the Deployer.
     */
    public void registerDeployedClass(Class<?> clazz) {
        deployedClasses.put(clazz.getName(), clazz);
    }

    /**
     * Get all registered deployed classes.
     */
    public Map<String, Class<?>> getDeployedClasses() {
        return Collections.unmodifiableMap(deployedClasses);
    }

    // ==================== Package Management ====================

    /**
     * Search for packages matching a pattern.
     */
    public List<String> searchPackages(String pattern) {
        return packages.searchPackages(pattern);
    }

    /**
     * Register a package for agent access.
     */
    public boolean registerPackage(String packageName) {
        return packages.register(packageName);
    }

    /**
     * Unregister a package.
     */
    public boolean unregisterPackage(String packageName) {
        return packages.unregister(packageName);
    }

    /**
     * Get all registered packages.
     */
    public Set<String> getRegisteredPackages() {
        return packages.getRegistered();
    }

    // ==================== Class Discovery ====================

    /**
     * List classes in a registered package.
     * Includes both classes from the classpath and dynamically deployed classes.
     */
    public List<ClassInfo> listClasses(String packageName) {
        // Get classes from classpath scanning
        List<Class<?>> classpathClasses = packages.getClassesInPackage(packageName);

        // Get deployed classes in this package
        List<Class<?>> deployedInPackage = deployedClasses.values().stream()
            .filter(clazz -> clazz.getPackageName().equals(packageName))
            .toList();

        // Merge and deduplicate by class name
        Set<String> seen = new HashSet<>();
        List<Class<?>> allClasses = new ArrayList<>();

        for (Class<?> clazz : classpathClasses) {
            if (seen.add(clazz.getName())) {
                allClasses.add(clazz);
            }
        }
        for (Class<?> clazz : deployedInPackage) {
            if (seen.add(clazz.getName())) {
                allClasses.add(clazz);
            }
        }

        return allClasses.stream()
            .map(this::buildClassInfo)
            .sorted(Comparator.comparing(ClassInfo::name))
            .toList();
    }

    /**
     * Get detailed info about a class.
     */
    public ClassInfo getClassInfo(String className) {
        if (!packages.canAccess(className)) {
            throw new IllegalArgumentException("Class not in registered package: " + className);
        }

        try {
            Class<?> clazz = Class.forName(className, true, classLoader);
            return buildClassInfo(clazz);
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("Class not found: " + className, e);
        }
    }

    private ClassInfo buildClassInfo(Class<?> clazz) {
        return new ClassInfo(
            clazz.getSimpleName(),
            clazz.getPackageName(),
            clazz.getName(),
            buildConstructorInfos(clazz),
            buildMethodInfos(clazz),
            buildFieldInfos(clazz),
            clazz.isInterface(),
            Modifier.isAbstract(clazz.getModifiers()),
            clazz.isEnum()
        );
    }

    private List<ConstructorInfo> buildConstructorInfos(Class<?> clazz) {
        return Arrays.stream(clazz.getConstructors())
            .map(ctor -> new ConstructorInfo(
                buildParameterInfos(ctor.getParameters()),
                Modifier.isPublic(ctor.getModifiers())
            ))
            .toList();
    }

    private List<MethodInfo> buildMethodInfos(Class<?> clazz) {
        return Arrays.stream(clazz.getMethods())
            .filter(m -> !m.getDeclaringClass().equals(Object.class)) // Skip Object methods
            .map(method -> new MethodInfo(
                method.getName(),
                buildParameterInfos(method.getParameters()),
                method.getReturnType().getSimpleName(),
                Modifier.isStatic(method.getModifiers()),
                Modifier.isPublic(method.getModifiers())
            ))
            .sorted(Comparator.comparing(MethodInfo::name))
            .toList();
    }

    private List<FieldInfo> buildFieldInfos(Class<?> clazz) {
        return Arrays.stream(clazz.getFields())
            .map(field -> new FieldInfo(
                field.getName(),
                field.getType().getSimpleName(),
                Modifier.isStatic(field.getModifiers()),
                Modifier.isFinal(field.getModifiers()),
                Modifier.isPublic(field.getModifiers())
            ))
            .sorted(Comparator.comparing(FieldInfo::name))
            .toList();
    }

    private List<ParameterInfo> buildParameterInfos(Parameter[] params) {
        List<ParameterInfo> infos = new ArrayList<>();
        for (int i = 0; i < params.length; i++) {
            infos.add(new ParameterInfo(
                params[i].getName(),
                params[i].getType().getSimpleName(),
                i
            ));
        }
        return infos;
    }

    // ==================== Instance Lifecycle ====================

    /**
     * Create an instance of a class.
     * @param className fully qualified class name
     * @param args constructor arguments
     * @return instance ID
     */
    public String createInstance(String className, List<Object> args) {
        if (!packages.canAccess(className)) {
            throw new IllegalArgumentException("Class not in registered package: " + className);
        }

        try {
            Class<?> clazz = Class.forName(className, true, classLoader);
            Object instance = instantiate(clazz, args);
            return instances.register(instance);
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("Class not found: " + className, e);
        }
    }

    private Object instantiate(Class<?> clazz, List<Object> args) {
        Object[] argArray = args != null ? args.toArray() : new Object[0];

        // Find matching constructor
        for (Constructor<?> ctor : clazz.getConstructors()) {
            if (ctor.getParameterCount() == argArray.length) {
                try {
                    Object[] convertedArgs = convertArguments(ctor.getParameterTypes(), argArray);
                    return ctor.newInstance(convertedArgs);
                } catch (IllegalArgumentException e) {
                    // Try next constructor
                } catch (InstantiationException | IllegalAccessException | InvocationTargetException e) {
                    throw new RuntimeException("Failed to instantiate " + clazz.getName(), e);
                }
            }
        }

        throw new IllegalArgumentException("No matching constructor found for " + clazz.getName() +
            " with " + argArray.length + " arguments");
    }

    /**
     * Get all managed instances.
     */
    public List<InstanceInfo> listInstances() {
        return instances.listAll();
    }

    /**
     * Get info about a specific instance.
     */
    public InstanceInfo getInstanceInfo(String instanceId) {
        return instances.getInfo(instanceId);
    }

    /**
     * Destroy an instance.
     */
    public boolean destroyInstance(String instanceId) {
        return instances.destroy(instanceId);
    }

    // ==================== Method Invocation ====================

    /**
     * Invoke an instance method.
     */
    public Object invokeMethod(String instanceId, String methodName, List<Object> args) {
        Object instance = instances.get(instanceId);
        Class<?> clazz = instance.getClass();

        // Verify class is still accessible
        if (!packages.canAccess(clazz.getName())) {
            throw new IllegalArgumentException("Instance class no longer accessible: " + clazz.getName());
        }

        return invoke(instance, clazz, methodName, args);
    }

    /**
     * Invoke a static method.
     */
    public Object invokeStatic(String className, String methodName, List<Object> args) {
        if (!packages.canAccess(className)) {
            throw new IllegalArgumentException("Class not in registered package: " + className);
        }

        try {
            Class<?> clazz = Class.forName(className, true, classLoader);
            return invoke(null, clazz, methodName, args);
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("Class not found: " + className, e);
        }
    }

    private Object invoke(Object instance, Class<?> clazz, String methodName, List<Object> args) {
        Object[] argArray = args != null ? args.toArray() : new Object[0];

        // Find matching method
        for (Method method : clazz.getMethods()) {
            if (method.getName().equals(methodName) && method.getParameterCount() == argArray.length) {
                boolean isStatic = Modifier.isStatic(method.getModifiers());
                if ((instance == null) != isStatic) {
                    continue; // Static mismatch
                }

                try {
                    Object[] convertedArgs = convertArguments(method.getParameterTypes(), argArray);
                    return method.invoke(instance, convertedArgs);
                } catch (IllegalArgumentException e) {
                    // Try next method with same name
                } catch (IllegalAccessException | InvocationTargetException e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    throw new RuntimeException("Method invocation failed: " + cause.getMessage(), cause);
                }
            }
        }

        throw new IllegalArgumentException("No matching method '" + methodName + "' found on " +
            clazz.getName() + " with " + argArray.length + " arguments");
    }

    /**
     * Convert arguments to match parameter types.
     * Handles basic type conversions from JSON-like input.
     */
    private Object[] convertArguments(Class<?>[] paramTypes, Object[] args) {
        if (paramTypes.length != args.length) {
            throw new IllegalArgumentException("Argument count mismatch");
        }

        Object[] converted = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            converted[i] = convertArgument(paramTypes[i], args[i]);
        }
        return converted;
    }

    private Object convertArgument(Class<?> targetType, Object value) {
        if (value == null) {
            return null;
        }

        Class<?> valueType = value.getClass();

        // Direct match
        if (targetType.isAssignableFrom(valueType)) {
            return value;
        }

        // Handle primitives and their wrappers
        if (targetType == int.class || targetType == Integer.class) {
            if (value instanceof Number n) return n.intValue();
            if (value instanceof String s) return Integer.parseInt(s);
        }
        if (targetType == long.class || targetType == Long.class) {
            if (value instanceof Number n) return n.longValue();
            if (value instanceof String s) return Long.parseLong(s);
        }
        if (targetType == double.class || targetType == Double.class) {
            if (value instanceof Number n) return n.doubleValue();
            if (value instanceof String s) return Double.parseDouble(s);
        }
        if (targetType == float.class || targetType == Float.class) {
            if (value instanceof Number n) return n.floatValue();
            if (value instanceof String s) return Float.parseFloat(s);
        }
        if (targetType == boolean.class || targetType == Boolean.class) {
            if (value instanceof Boolean b) return b;
            if (value instanceof String s) return Boolean.parseBoolean(s);
        }
        if (targetType == String.class) {
            return value.toString();
        }

        // Handle arrays from Lists
        if (targetType.isArray() && value instanceof List<?> list) {
            Class<?> componentType = targetType.getComponentType();
            Object array = Array.newInstance(componentType, list.size());
            for (int i = 0; i < list.size(); i++) {
                Array.set(array, i, convertArgument(componentType, list.get(i)));
            }
            return array;
        }

        throw new IllegalArgumentException("Cannot convert " + valueType.getName() + " to " + targetType.getName());
    }

    // ==================== Accessors ====================

    public PackageRegistry getPackageRegistry() {
        return packages;
    }

    public InstanceRegistry getInstanceRegistry() {
        return instances;
    }
}
