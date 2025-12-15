package com.god.introspect;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

/**
 * Registry for tracking which packages the agent can access.
 * Provides classpath scanning to discover available packages and classes.
 */
public class PackageRegistry {

    private final Set<String> registered = ConcurrentHashMap.newKeySet();
    private final Set<String> blocked;
    private ClassLoader classLoader;

    // Cache for discovered packages
    private volatile Set<String> packageCache;

    // GOD BINARY has no restrictions - full access to all packages
    private static final Set<String> DEFAULT_BLOCKED = Set.of();

    public PackageRegistry() {
        this(Thread.currentThread().getContextClassLoader(), DEFAULT_BLOCKED);
    }

    public PackageRegistry(ClassLoader classLoader, Set<String> blocked) {
        this.classLoader = classLoader;
        this.blocked = blocked != null ? Set.copyOf(blocked) : DEFAULT_BLOCKED;
    }

    /**
     * Set the classloader to use for loading classes.
     * This should be set to the Deployer's classloader to access dynamically deployed classes.
     * Clears the package cache to force re-discovery with the new classloader.
     */
    public void setClassLoader(ClassLoader classLoader) {
        this.classLoader = classLoader;
        this.packageCache = null; // Clear cache to re-discover with new classloader
    }

    /**
     * Get the current classloader.
     */
    public ClassLoader getClassLoader() {
        return classLoader;
    }

    /**
     * Register a package for agent access.
     * @return true if newly registered, false if already registered or blocked
     */
    public boolean register(String packageName) {
        if (packageName == null || packageName.isBlank()) {
            return false;
        }
        if (isBlocked(packageName)) {
            return false;
        }
        return registered.add(packageName);
    }

    /**
     * Unregister a package.
     * @return true if was registered
     */
    public boolean unregister(String packageName) {
        return registered.remove(packageName);
    }

    /**
     * Check if a package is registered.
     */
    public boolean isRegistered(String packageName) {
        return registered.contains(packageName);
    }

    /**
     * Check if a package or any parent is blocked.
     */
    public boolean isBlocked(String packageName) {
        for (String blockedPkg : blocked) {
            if (packageName.equals(blockedPkg) || packageName.startsWith(blockedPkg + ".")
                || blockedPkg.endsWith(".") && packageName.startsWith(blockedPkg)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Check if a class can be accessed (its package is registered and not blocked).
     */
    public boolean canAccess(String className) {
        int lastDot = className.lastIndexOf('.');
        if (lastDot < 0) {
            return false; // Default package not supported
        }
        String packageName = className.substring(0, lastDot);
        return isRegistered(packageName) && !isBlocked(packageName);
    }

    /**
     * Get all registered packages.
     */
    public Set<String> getRegistered() {
        return Set.copyOf(registered);
    }

    /**
     * Search for packages on the classpath matching a pattern.
     * Pattern supports wildcards: * matches any sequence within a segment, ** matches any segments.
     * Example: "com.god.*" matches com.god.core, com.god.tools
     * Example: "com.**" matches com.god.core, com.example.foo.bar
     */
    public List<String> searchPackages(String pattern) {
        Set<String> allPackages = discoverPackages();
        Pattern regex = patternToRegex(pattern);

        return allPackages.stream()
            .filter(pkg -> regex.matcher(pkg).matches())
            .filter(pkg -> !isBlocked(pkg))
            .sorted()
            .toList();
    }

    /**
     * Get all classes in a registered package.
     * @throws IllegalArgumentException if package is not registered
     */
    public List<Class<?>> getClassesInPackage(String packageName) {
        if (!isRegistered(packageName)) {
            throw new IllegalArgumentException("Package not registered: " + packageName);
        }
        if (isBlocked(packageName)) {
            throw new IllegalArgumentException("Package is blocked: " + packageName);
        }

        List<Class<?>> classes = new ArrayList<>();
        String packagePath = packageName.replace('.', '/');

        try {
            Enumeration<URL> resources = classLoader.getResources(packagePath);
            while (resources.hasMoreElements()) {
                URL resource = resources.nextElement();
                String protocol = resource.getProtocol();

                if ("file".equals(protocol)) {
                    scanDirectory(new File(resource.toURI()), packageName, classes);
                } else if ("jar".equals(protocol)) {
                    scanJar(resource, packageName, classes);
                }
            }
        } catch (Exception e) {
            // Log and continue
        }

        // Also try scanning the classpath URLs directly
        if (classLoader instanceof URLClassLoader urlClassLoader) {
            for (URL url : urlClassLoader.getURLs()) {
                try {
                    scanUrl(url, packageName, classes);
                } catch (Exception e) {
                    // Continue
                }
            }
        }

        return classes;
    }

    /**
     * Discover all packages on the classpath.
     */
    private Set<String> discoverPackages() {
        if (packageCache != null) {
            return packageCache;
        }

        Set<String> packages = ConcurrentHashMap.newKeySet();

        try {
            // Get system class path
            String classpath = System.getProperty("java.class.path", "");
            String[] paths = classpath.split(File.pathSeparator);

            for (String path : paths) {
                File file = new File(path);
                if (file.exists()) {
                    if (file.isDirectory()) {
                        scanDirectoryForPackages(file, "", packages);
                    } else if (file.getName().endsWith(".jar")) {
                        scanJarForPackages(file, packages);
                    }
                }
            }
        } catch (Exception e) {
            // Log and continue
        }

        packageCache = packages;
        return packages;
    }

    private void scanDirectoryForPackages(File dir, String packagePrefix, Set<String> packages) {
        File[] files = dir.listFiles();
        if (files == null) return;

        boolean hasClassFiles = false;
        for (File file : files) {
            if (file.isDirectory()) {
                String subPackage = packagePrefix.isEmpty() ? file.getName() : packagePrefix + "." + file.getName();
                scanDirectoryForPackages(file, subPackage, packages);
            } else if (file.getName().endsWith(".class")) {
                hasClassFiles = true;
            }
        }

        if (hasClassFiles && !packagePrefix.isEmpty()) {
            packages.add(packagePrefix);
        }
    }

    private void scanJarForPackages(File jarFile, Set<String> packages) {
        try (JarFile jar = new JarFile(jarFile)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.endsWith(".class") && !name.contains("$")) {
                    int lastSlash = name.lastIndexOf('/');
                    if (lastSlash > 0) {
                        String packageName = name.substring(0, lastSlash).replace('/', '.');
                        packages.add(packageName);
                    }
                }
            }
        } catch (IOException e) {
            // Continue
        }
    }

    private void scanDirectory(File dir, String packageName, List<Class<?>> classes) {
        File[] files = dir.listFiles();
        if (files == null) return;

        for (File file : files) {
            if (file.isFile() && file.getName().endsWith(".class")) {
                String className = packageName + "." + file.getName().replace(".class", "");
                if (!className.contains("$")) { // Skip inner classes
                    tryLoadClass(className, classes);
                }
            }
        }
    }

    private void scanJar(URL jarUrl, String packageName, List<Class<?>> classes) {
        String jarPath = jarUrl.getPath();
        int bangIndex = jarPath.indexOf('!');
        if (bangIndex > 0) {
            jarPath = jarPath.substring(5, bangIndex); // Remove "file:" and "!/..."
        }

        try (JarFile jar = new JarFile(jarPath)) {
            String packagePath = packageName.replace('.', '/') + "/";
            Enumeration<JarEntry> entries = jar.entries();

            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.startsWith(packagePath) && name.endsWith(".class")) {
                    // Only direct children (not sub-packages)
                    String relativeName = name.substring(packagePath.length());
                    if (!relativeName.contains("/") && !relativeName.contains("$")) {
                        String className = packageName + "." + relativeName.replace(".class", "");
                        tryLoadClass(className, classes);
                    }
                }
            }
        } catch (IOException e) {
            // Continue
        }
    }

    private void scanUrl(URL url, String packageName, List<Class<?>> classes) throws Exception {
        String protocol = url.getProtocol();
        if ("file".equals(protocol)) {
            File file = new File(url.toURI());
            if (file.isDirectory()) {
                File packageDir = new File(file, packageName.replace('.', '/'));
                if (packageDir.exists() && packageDir.isDirectory()) {
                    scanDirectory(packageDir, packageName, classes);
                }
            } else if (file.getName().endsWith(".jar")) {
                try (JarFile jar = new JarFile(file)) {
                    String packagePath = packageName.replace('.', '/') + "/";
                    Enumeration<JarEntry> entries = jar.entries();
                    while (entries.hasMoreElements()) {
                        JarEntry entry = entries.nextElement();
                        String name = entry.getName();
                        if (name.startsWith(packagePath) && name.endsWith(".class")) {
                            String relativeName = name.substring(packagePath.length());
                            if (!relativeName.contains("/") && !relativeName.contains("$")) {
                                String className = packageName + "." + relativeName.replace(".class", "");
                                tryLoadClass(className, classes);
                            }
                        }
                    }
                }
            }
        }
    }

    private void tryLoadClass(String className, List<Class<?>> classes) {
        try {
            Class<?> clazz = Class.forName(className, false, classLoader);
            classes.add(clazz);
        } catch (ClassNotFoundException | NoClassDefFoundError e) {
            // Skip
        }
    }

    private Pattern patternToRegex(String pattern) {
        StringBuilder regex = new StringBuilder("^");
        int i = 0;
        while (i < pattern.length()) {
            char c = pattern.charAt(i);
            if (c == '*') {
                if (i + 1 < pattern.length() && pattern.charAt(i + 1) == '*') {
                    // ** matches any segments
                    regex.append(".*");
                    i += 2;
                } else {
                    // * matches within a segment (no dots)
                    regex.append("[^.]*");
                    i++;
                }
            } else if (c == '.') {
                regex.append("\\.");
                i++;
            } else {
                regex.append(Pattern.quote(String.valueOf(c)));
                i++;
            }
        }
        regex.append("$");
        return Pattern.compile(regex.toString());
    }

    /**
     * Clear the package cache to force re-discovery.
     */
    public void clearCache() {
        packageCache = null;
    }
}
