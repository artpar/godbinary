package com.god.introspect;

import org.junit.jupiter.api.*;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Introspector Tests")
class IntrospectorTest {

    private Introspector introspector;

    @BeforeEach
    void setUp() {
        introspector = new Introspector();
    }

    // ==================== Package Registry Tests ====================

    @Nested
    @DisplayName("Package Management")
    class PackageManagementTests {

        @Test
        @DisplayName("Register package")
        void registerPackage() {
            assertTrue(introspector.registerPackage("com.god.introspect"));
            assertTrue(introspector.getRegisteredPackages().contains("com.god.introspect"));
        }

        @Test
        @DisplayName("Register same package twice returns false")
        void registerPackageTwice() {
            assertTrue(introspector.registerPackage("com.god.introspect"));
            assertFalse(introspector.registerPackage("com.god.introspect"));
        }

        @Test
        @DisplayName("Unregister package")
        void unregisterPackage() {
            introspector.registerPackage("com.god.introspect");
            assertTrue(introspector.unregisterPackage("com.god.introspect"));
            assertFalse(introspector.getRegisteredPackages().contains("com.god.introspect"));
        }

        @Test
        @DisplayName("Unregister non-registered package returns false")
        void unregisterNonRegistered() {
            assertFalse(introspector.unregisterPackage("com.nonexistent"));
        }

        @Test
        @DisplayName("Search packages finds matches")
        void searchPackages() {
            List<String> packages = introspector.searchPackages("com.god.**");
            assertFalse(packages.isEmpty());
            assertTrue(packages.stream().allMatch(p -> p.startsWith("com.god.")));
        }

        @Test
        @DisplayName("All packages can be registered (GOD BINARY has no restrictions)")
        void allPackagesAllowed() {
            // GOD BINARY has no blocked packages - full access to all
            assertTrue(introspector.registerPackage("java.lang.reflect"));
            assertTrue(introspector.getRegisteredPackages().contains("java.lang.reflect"));
        }
    }

    // ==================== Class Discovery Tests ====================

    @Nested
    @DisplayName("Class Discovery")
    class ClassDiscoveryTests {

        @Test
        @DisplayName("List classes in registered package")
        void listClasses() {
            introspector.registerPackage("com.god.introspect");
            List<ClassInfo> classes = introspector.listClasses("com.god.introspect");

            assertFalse(classes.isEmpty());
            assertTrue(classes.stream().anyMatch(c -> c.name().equals("Introspector")));
            assertTrue(classes.stream().anyMatch(c -> c.name().equals("PackageRegistry")));
        }

        @Test
        @DisplayName("List classes in non-registered package throws")
        void listClassesNotRegistered() {
            assertThrows(IllegalArgumentException.class, () ->
                introspector.listClasses("com.god.introspect"));
        }

        @Test
        @DisplayName("Get class info")
        void getClassInfo() {
            introspector.registerPackage("com.god.introspect");
            ClassInfo info = introspector.getClassInfo("com.god.introspect.Introspector");

            assertEquals("Introspector", info.name());
            assertEquals("com.god.introspect", info.packageName());
            assertFalse(info.isInterface());
            assertFalse(info.isAbstract());

            // Check has methods
            assertTrue(info.methods().stream().anyMatch(m -> m.name().equals("registerPackage")));
            assertTrue(info.methods().stream().anyMatch(m -> m.name().equals("createInstance")));
        }

        @Test
        @DisplayName("Get class info for non-accessible class throws")
        void getClassInfoNotAccessible() {
            assertThrows(IllegalArgumentException.class, () ->
                introspector.getClassInfo("com.god.introspect.Introspector"));
        }
    }

    // ==================== Instance Lifecycle Tests ====================

    @Nested
    @DisplayName("Instance Lifecycle")
    class InstanceLifecycleTests {

        @BeforeEach
        void registerPackage() {
            // Use our own package that's on the classpath, not JDK modules
            introspector.registerPackage("com.god.introspect");
        }

        @Test
        @DisplayName("Create instance with default constructor")
        void createInstanceDefault() {
            String id = introspector.createInstance("com.god.introspect.InstanceRegistry", List.of());
            assertNotNull(id);
            assertTrue(id.startsWith("inst_"));

            List<InstanceInfo> instances = introspector.listInstances();
            assertEquals(1, instances.size());
            assertEquals("com.god.introspect.InstanceRegistry", instances.get(0).className());
        }

        @Test
        @DisplayName("Destroy instance")
        void destroyInstance() {
            String id = introspector.createInstance("com.god.introspect.InstanceRegistry", List.of());
            assertTrue(introspector.destroyInstance(id));
            assertTrue(introspector.listInstances().isEmpty());
        }

        @Test
        @DisplayName("Destroy non-existent instance returns false")
        void destroyNonExistent() {
            assertFalse(introspector.destroyInstance("inst_nonexistent"));
        }

        @Test
        @DisplayName("Create instance for non-accessible class throws")
        void createInstanceNotAccessible() {
            // Don't register the package first
            Introspector fresh = new Introspector();
            assertThrows(IllegalArgumentException.class, () ->
                fresh.createInstance("com.god.introspect.Introspector", List.of()));
        }
    }

    // ==================== Method Invocation Tests ====================

    @Nested
    @DisplayName("Method Invocation")
    class MethodInvocationTests {

        @BeforeEach
        void registerPackage() {
            introspector.registerPackage("com.god.introspect");
        }

        @Test
        @DisplayName("Invoke instance method with no args")
        void invokeNoArgs() {
            String id = introspector.createInstance("com.god.introspect.InstanceRegistry", List.of());
            Object result = introspector.invokeMethod(id, "size", List.of());
            assertEquals(0, result);
        }

        @Test
        @DisplayName("Invoke instance method with args")
        void invokeWithArgs() {
            String id = introspector.createInstance("com.god.introspect.InstanceRegistry", List.of());

            // Register an object and get back its ID
            Object registeredId = introspector.invokeMethod(id, "register", List.of("test-object"));
            assertNotNull(registeredId);
            assertTrue(registeredId.toString().startsWith("inst_"));

            // Now size should be 1
            Object size = introspector.invokeMethod(id, "size", List.of());
            assertEquals(1, size);
        }

        @Test
        @DisplayName("Invoke method on non-existent instance throws")
        void invokeOnNonExistent() {
            assertThrows(IllegalArgumentException.class, () ->
                introspector.invokeMethod("inst_fake", "size", List.of()));
        }

        @Test
        @DisplayName("Invoke non-existent method throws")
        void invokeNonExistentMethod() {
            String id = introspector.createInstance("com.god.introspect.InstanceRegistry", List.of());
            assertThrows(IllegalArgumentException.class, () ->
                introspector.invokeMethod(id, "nonExistentMethod", List.of()));
        }

        @Test
        @DisplayName("Invoke static on non-accessible class throws")
        void invokeStaticNotAccessible() {
            Introspector fresh = new Introspector();
            assertThrows(IllegalArgumentException.class, () ->
                fresh.invokeStatic("com.god.introspect.Introspector", "toString", List.of()));
        }
    }

    // ==================== Instance Registry Tests ====================

    @Nested
    @DisplayName("Instance Registry")
    class InstanceRegistryTests {

        private InstanceRegistry registry;

        @BeforeEach
        void setUp() {
            registry = new InstanceRegistry();
        }

        @Test
        @DisplayName("Register and get instance")
        void registerAndGet() {
            String id = registry.register("test");
            Object instance = registry.get(id);
            assertEquals("test", instance);
        }

        @Test
        @DisplayName("Get non-existent throws")
        void getNonExistent() {
            assertThrows(IllegalArgumentException.class, () -> registry.get("fake_id"));
        }

        @Test
        @DisplayName("GetOrNull returns null for non-existent")
        void getOrNullNonExistent() {
            assertNull(registry.getOrNull("fake_id"));
        }

        @Test
        @DisplayName("Exists check")
        void existsCheck() {
            String id = registry.register("test");
            assertTrue(registry.exists(id));
            assertFalse(registry.exists("fake_id"));
        }

        @Test
        @DisplayName("Clear all instances")
        void clearAll() {
            registry.register("test1");
            registry.register("test2");
            assertEquals(2, registry.size());

            registry.clear();
            assertEquals(0, registry.size());
        }
    }

    // ==================== Package Registry Tests ====================

    @Nested
    @DisplayName("Package Registry")
    class PackageRegistryTests {

        private PackageRegistry registry;

        @BeforeEach
        void setUp() {
            registry = new PackageRegistry();
        }

        @Test
        @DisplayName("Can access registered package class")
        void canAccessRegistered() {
            registry.register("com.god.introspect");
            assertTrue(registry.canAccess("com.god.introspect.Introspector"));
        }

        @Test
        @DisplayName("Cannot access non-registered package class")
        void cannotAccessNonRegistered() {
            assertFalse(registry.canAccess("com.god.introspect.Introspector"));
        }

        @Test
        @DisplayName("Can access all packages (GOD BINARY has no restrictions)")
        void canAccessAllPackages() {
            // GOD BINARY has no blocked packages - full access
            registry.register("java.lang.reflect");
            assertTrue(registry.canAccess("java.lang.reflect.Method"));
        }

        @Test
        @DisplayName("Pattern matching with single wildcard")
        void patternSingleWildcard() {
            List<String> packages = registry.searchPackages("com.god.*");
            // Should match com.god.introspect but not com.god.introspect.sub
            for (String pkg : packages) {
                assertTrue(pkg.startsWith("com.god."));
                // Count dots after com.god.
                String after = pkg.substring("com.god.".length());
                assertFalse(after.contains("."), "Should not contain sub-packages: " + pkg);
            }
        }

        @Test
        @DisplayName("Pattern matching with double wildcard")
        void patternDoubleWildcard() {
            List<String> packages = registry.searchPackages("com.**");
            // Should match any com.* packages at any depth
            for (String pkg : packages) {
                assertTrue(pkg.startsWith("com."));
            }
        }

        @Test
        @DisplayName("Get registered packages returns copy")
        void getRegisteredReturnsCopy() {
            registry.register("com.god.introspect");
            Set<String> registered = registry.getRegistered();
            assertThrows(UnsupportedOperationException.class, () -> registered.add("test"));
        }
    }
}
