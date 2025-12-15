package com.god.introspect;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.god.llm.tool.ToolDefinition;
import com.god.llm.tool.ToolRegistry;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Registers introspection meta-tools with a ToolRegistry.
 * These tools allow the agent to discover, instantiate, and invoke
 * any method in registered packages.
 */
public class IntrospectorTools {

    private static final ObjectMapper JSON = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final Introspector introspector;

    public IntrospectorTools() {
        this(new Introspector());
    }

    public IntrospectorTools(Introspector introspector) {
        this.introspector = introspector;
    }

    /**
     * Register all introspection tools with the given registry.
     */
    public void registerWith(ToolRegistry registry) {
        // Package management
        registry.register(searchPackagesTool(), this::searchPackages);
        registry.register(registerPackageTool(), this::registerPackage);
        registry.register(unregisterPackageTool(), this::unregisterPackage);
        registry.register(listRegisteredTool(), this::listRegistered);

        // Class discovery
        registry.register(listClassesTool(), this::listClasses);
        registry.register(getClassInfoTool(), this::getClassInfo);

        // Instance lifecycle
        registry.register(createInstanceTool(), this::createInstance);
        registry.register(listInstancesTool(), this::listInstances);
        registry.register(destroyInstanceTool(), this::destroyInstance);

        // Method invocation
        registry.register(invokeMethodTool(), this::invokeMethod);
        registry.register(invokeStaticTool(), this::invokeStatic);
    }

    // ==================== Tool Definitions ====================

    private ToolDefinition searchPackagesTool() {
        return ToolDefinition.builder("search_packages")
            .description("Search for packages on the classpath matching a pattern. " +
                "Use * to match within a segment, ** to match any segments. " +
                "Example: 'com.god.*' matches com.god.core, com.god.tools")
            .property("pattern", "string", "Package pattern to search for")
            .required("pattern")
            .build();
    }

    private ToolDefinition registerPackageTool() {
        return ToolDefinition.builder("register_package")
            .description("Register a package to enable access to its classes and methods. " +
                "You must register a package before you can list classes, create instances, or invoke methods in it.")
            .property("package_name", "string", "Fully qualified package name (e.g., 'com.god.core')")
            .required("package_name")
            .build();
    }

    private ToolDefinition unregisterPackageTool() {
        return ToolDefinition.builder("unregister_package")
            .description("Unregister a package to remove access to its classes.")
            .property("package_name", "string", "Package name to unregister")
            .required("package_name")
            .build();
    }

    private ToolDefinition listRegisteredTool() {
        return ToolDefinition.builder("list_registered_packages")
            .description("List all currently registered packages that you can access.")
            .build();
    }

    private ToolDefinition listClassesTool() {
        return ToolDefinition.builder("list_classes")
            .description("List all classes in a registered package.")
            .property("package_name", "string", "Package name (must be registered)")
            .required("package_name")
            .build();
    }

    private ToolDefinition getClassInfoTool() {
        return ToolDefinition.builder("get_class_info")
            .description("Get detailed information about a class including its constructors, methods, and fields.")
            .property("class_name", "string", "Fully qualified class name (e.g., 'com.god.core.MyClass')")
            .required("class_name")
            .build();
    }

    private ToolDefinition createInstanceTool() {
        return ToolDefinition.builder("create_instance")
            .description("Create an instance of a class. Returns an instance ID that can be used for method invocation.")
            .property("class_name", "string", "Fully qualified class name")
            .property("args", "array", "Constructor arguments (empty array for default constructor)")
            .required("class_name")
            .build();
    }

    private ToolDefinition listInstancesTool() {
        return ToolDefinition.builder("list_instances")
            .description("List all currently managed instances.")
            .build();
    }

    private ToolDefinition destroyInstanceTool() {
        return ToolDefinition.builder("destroy_instance")
            .description("Destroy a managed instance and release its resources.")
            .property("instance_id", "string", "The instance ID returned from create_instance")
            .required("instance_id")
            .build();
    }

    private ToolDefinition invokeMethodTool() {
        return ToolDefinition.builder("invoke_method")
            .description("Invoke a method on a managed instance.")
            .property("instance_id", "string", "The instance ID")
            .property("method_name", "string", "Name of the method to invoke")
            .property("args", "array", "Method arguments (empty array for no arguments)")
            .required("instance_id", "method_name")
            .build();
    }

    private ToolDefinition invokeStaticTool() {
        return ToolDefinition.builder("invoke_static")
            .description("Invoke a static method on a class.")
            .property("class_name", "string", "Fully qualified class name")
            .property("method_name", "string", "Name of the static method")
            .property("args", "array", "Method arguments (empty array for no arguments)")
            .required("class_name", "method_name")
            .build();
    }

    // ==================== Tool Executors ====================

    private ToolResult searchPackages(ToolUse use) {
        try {
            String pattern = use.getString("pattern");
            List<String> packages = introspector.searchPackages(pattern);
            return ToolResult.success(use.id(), toJson(packages));
        } catch (Exception e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult registerPackage(ToolUse use) {
        try {
            String packageName = use.getString("package_name");
            boolean registered = introspector.registerPackage(packageName);
            if (registered) {
                return ToolResult.success(use.id(), "Package '" + packageName + "' registered successfully");
            } else {
                return ToolResult.success(use.id(), "Package '" + packageName + "' was already registered or is blocked");
            }
        } catch (Exception e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult unregisterPackage(ToolUse use) {
        try {
            String packageName = use.getString("package_name");
            boolean removed = introspector.unregisterPackage(packageName);
            if (removed) {
                return ToolResult.success(use.id(), "Package '" + packageName + "' unregistered");
            } else {
                return ToolResult.success(use.id(), "Package '" + packageName + "' was not registered");
            }
        } catch (Exception e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult listRegistered(ToolUse use) {
        try {
            Set<String> packages = introspector.getRegisteredPackages();
            return ToolResult.success(use.id(), toJson(packages));
        } catch (Exception e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult listClasses(ToolUse use) {
        try {
            String packageName = use.getString("package_name");
            List<ClassInfo> classes = introspector.listClasses(packageName);
            return ToolResult.success(use.id(), toJson(classListToMaps(classes)));
        } catch (Exception e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult getClassInfo(ToolUse use) {
        try {
            String className = use.getString("class_name");
            ClassInfo info = introspector.getClassInfo(className);
            return ToolResult.success(use.id(), toJson(classInfoToMap(info)));
        } catch (Exception e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult createInstance(ToolUse use) {
        try {
            String className = use.getString("class_name");
            List<Object> args = getArgs(use);
            String instanceId = introspector.createInstance(className, args);
            return ToolResult.success(use.id(), toJson(Map.of("instance_id", instanceId)));
        } catch (Exception e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult listInstances(ToolUse use) {
        try {
            List<InstanceInfo> instances = introspector.listInstances();
            return ToolResult.success(use.id(), toJson(instances));
        } catch (Exception e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult destroyInstance(ToolUse use) {
        try {
            String instanceId = use.getString("instance_id");
            boolean destroyed = introspector.destroyInstance(instanceId);
            if (destroyed) {
                return ToolResult.success(use.id(), "Instance '" + instanceId + "' destroyed");
            } else {
                return ToolResult.success(use.id(), "Instance '" + instanceId + "' not found");
            }
        } catch (Exception e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult invokeMethod(ToolUse use) {
        try {
            String instanceId = use.getString("instance_id");
            String methodName = use.getString("method_name");
            List<Object> args = getArgs(use);
            Object result = introspector.invokeMethod(instanceId, methodName, args);
            return ToolResult.success(use.id(), toJson(result));
        } catch (Exception e) {
            return ToolResult.error(use.id(), e);
        }
    }

    private ToolResult invokeStatic(ToolUse use) {
        try {
            String className = use.getString("class_name");
            String methodName = use.getString("method_name");
            List<Object> args = getArgs(use);
            Object result = introspector.invokeStatic(className, methodName, args);
            return ToolResult.success(use.id(), toJson(result));
        } catch (Exception e) {
            return ToolResult.error(use.id(), e);
        }
    }

    // ==================== Helpers ====================

    @SuppressWarnings("unchecked")
    private List<Object> getArgs(ToolUse use) {
        Object args = use.input().get("args");
        if (args == null) {
            return new ArrayList<>();
        }
        if (args instanceof List<?> list) {
            return new ArrayList<>((List<Object>) list);
        }
        return new ArrayList<>();
    }

    /**
     * Convert any object to JSON using Jackson.
     */
    private String toJson(Object obj) {
        try {
            return JSON.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            // Fallback for non-serializable objects
            return "{\"type\":\"" + obj.getClass().getName() + "\",\"toString\":\"" +
                obj.toString().replace("\"", "\\\"") + "\"}";
        }
    }

    /**
     * Convert ClassInfo to a JSON-serializable map.
     */
    private Map<String, Object> classInfoToMap(ClassInfo info) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", info.name());
        map.put("fullName", info.fullName());
        map.put("package", info.packageName());
        map.put("isInterface", info.isInterface());
        map.put("isAbstract", info.isAbstract());
        map.put("isEnum", info.isEnum());

        map.put("constructors", info.constructors().stream()
            .map(c -> Map.of(
                "isPublic", c.isPublic(),
                "parameters", c.parameters().stream()
                    .map(p -> Map.of("name", p.name(), "type", p.type(), "index", p.index()))
                    .toList()
            ))
            .toList());

        map.put("methods", info.methods().stream()
            .map(m -> Map.of(
                "name", m.name(),
                "returnType", m.returnType(),
                "isStatic", m.isStatic(),
                "isPublic", m.isPublic(),
                "parameters", m.parameters().stream()
                    .map(p -> Map.of("name", p.name(), "type", p.type(), "index", p.index()))
                    .toList()
            ))
            .toList());

        map.put("fields", info.fields().stream()
            .map(f -> Map.of(
                "name", f.name(),
                "type", f.type(),
                "isStatic", f.isStatic(),
                "isFinal", f.isFinal()
            ))
            .toList());

        return map;
    }

    /**
     * Convert ClassInfo list to a simpler format for listing.
     */
    private List<Map<String, Object>> classListToMaps(List<ClassInfo> classes) {
        return classes.stream()
            .map(c -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", c.name());
                m.put("fullName", c.fullName());
                m.put("isInterface", c.isInterface());
                m.put("isAbstract", c.isAbstract());
                m.put("isEnum", c.isEnum());
                return m;
            })
            .toList();
    }

    public Introspector getIntrospector() {
        return introspector;
    }
}
