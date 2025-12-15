package com.god.introspect;

import com.god.llm.tool.DefaultToolRegistry;
import com.god.llm.tool.ToolRegistry;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("IntrospectorTools Tests")
class IntrospectorToolsTest {

    private ToolRegistry registry;
    private IntrospectorTools tools;

    @BeforeEach
    void setUp() {
        registry = new DefaultToolRegistry();
        tools = new IntrospectorTools();
        tools.registerWith(registry);
    }

    @Test
    @DisplayName("All tools are registered")
    void allToolsRegistered() {
        assertTrue(registry.hasTool("search_packages"));
        assertTrue(registry.hasTool("register_package"));
        assertTrue(registry.hasTool("unregister_package"));
        assertTrue(registry.hasTool("list_registered_packages"));
        assertTrue(registry.hasTool("list_classes"));
        assertTrue(registry.hasTool("get_class_info"));
        assertTrue(registry.hasTool("create_instance"));
        assertTrue(registry.hasTool("list_instances"));
        assertTrue(registry.hasTool("destroy_instance"));
        assertTrue(registry.hasTool("invoke_method"));
        assertTrue(registry.hasTool("invoke_static"));
    }

    @Test
    @DisplayName("search_packages returns results")
    void searchPackages() {
        ToolResult result = registry.execute(new ToolUse(
            "test_id", "search_packages", Map.of("pattern", "com.god.**")));

        assertFalse(result.isError());
        assertTrue(result.content().contains("com.god."));
    }

    @Test
    @DisplayName("register_package and list_registered_packages")
    void registerAndList() {
        ToolResult regResult = registry.execute(new ToolUse(
            "test_id", "register_package", Map.of("package_name", "com.god.introspect")));
        assertFalse(regResult.isError());
        assertTrue(regResult.content().contains("registered"));

        ToolResult listResult = registry.execute(new ToolUse(
            "test_id", "list_registered_packages", Map.of()));
        assertFalse(listResult.isError());
        assertTrue(listResult.content().contains("com.god.introspect"));
    }

    @Test
    @DisplayName("unregister_package")
    void unregisterPackage() {
        registry.execute(new ToolUse(
            "test_id", "register_package", Map.of("package_name", "com.god.introspect")));

        ToolResult result = registry.execute(new ToolUse(
            "test_id", "unregister_package", Map.of("package_name", "com.god.introspect")));

        assertFalse(result.isError());
        assertTrue(result.content().contains("unregistered"));
    }

    @Test
    @DisplayName("list_classes requires registered package")
    void listClassesRequiresRegistered() {
        ToolResult result = registry.execute(new ToolUse(
            "test_id", "list_classes", Map.of("package_name", "com.god.introspect")));

        assertTrue(result.isError());
        assertTrue(result.content().contains("not registered"));
    }

    @Test
    @DisplayName("list_classes returns class info")
    void listClasses() {
        registry.execute(new ToolUse(
            "test_id", "register_package", Map.of("package_name", "com.god.introspect")));

        ToolResult result = registry.execute(new ToolUse(
            "test_id", "list_classes", Map.of("package_name", "com.god.introspect")));

        assertFalse(result.isError());
        assertTrue(result.content().contains("Introspector"));
        assertTrue(result.content().contains("PackageRegistry"));
    }

    @Test
    @DisplayName("get_class_info returns detailed info")
    void getClassInfo() {
        registry.execute(new ToolUse(
            "test_id", "register_package", Map.of("package_name", "com.god.introspect")));

        ToolResult result = registry.execute(new ToolUse(
            "test_id", "get_class_info", Map.of("class_name", "com.god.introspect.InstanceRegistry")));

        assertFalse(result.isError());
        assertTrue(result.content().contains("\"name\":\"InstanceRegistry\""));
        assertTrue(result.content().contains("\"methods\":"));
        assertTrue(result.content().contains("\"constructors\":"));
    }

    @Test
    @DisplayName("create_instance returns instance ID")
    void createInstance() {
        registry.execute(new ToolUse(
            "test_id", "register_package", Map.of("package_name", "com.god.introspect")));

        ToolResult result = registry.execute(new ToolUse(
            "test_id", "create_instance", Map.of("class_name", "com.god.introspect.InstanceRegistry")));

        assertFalse(result.isError());
        assertTrue(result.content().contains("instance_id"));
        assertTrue(result.content().contains("inst_"));
    }

    @Test
    @DisplayName("list_instances shows created instances")
    void listInstances() {
        registry.execute(new ToolUse(
            "test_id", "register_package", Map.of("package_name", "com.god.introspect")));
        registry.execute(new ToolUse(
            "test_id", "create_instance", Map.of("class_name", "com.god.introspect.InstanceRegistry")));

        ToolResult result = registry.execute(new ToolUse(
            "test_id", "list_instances", Map.of()));

        assertFalse(result.isError());
        assertTrue(result.content().contains("com.god.introspect.InstanceRegistry"));
    }

    @Test
    @DisplayName("invoke_method on created instance")
    void invokeMethod() {
        registry.execute(new ToolUse(
            "test_id", "register_package", Map.of("package_name", "com.god.introspect")));

        // Create InstanceRegistry
        ToolResult createResult = registry.execute(new ToolUse(
            "test_id", "create_instance", Map.of("class_name", "com.god.introspect.InstanceRegistry")));
        String instanceId = extractInstanceId(createResult.content());

        // Invoke size()
        ToolResult sizeResult = registry.execute(new ToolUse(
            "test_id", "invoke_method",
            Map.of("instance_id", instanceId, "method_name", "size")));

        assertFalse(sizeResult.isError());
        assertEquals("0", sizeResult.content());
    }

    @Test
    @DisplayName("destroy_instance removes instance")
    void destroyInstance() {
        registry.execute(new ToolUse(
            "test_id", "register_package", Map.of("package_name", "com.god.introspect")));

        ToolResult createResult = registry.execute(new ToolUse(
            "test_id", "create_instance", Map.of("class_name", "com.god.introspect.InstanceRegistry")));
        String instanceId = extractInstanceId(createResult.content());

        ToolResult destroyResult = registry.execute(new ToolUse(
            "test_id", "destroy_instance", Map.of("instance_id", instanceId)));

        assertFalse(destroyResult.isError());
        assertTrue(destroyResult.content().contains("destroyed"));

        // Verify instance is gone
        ToolResult listResult = registry.execute(new ToolUse(
            "test_id", "list_instances", Map.of()));
        assertEquals("[]", listResult.content());
    }

    @Test
    @DisplayName("Full workflow: search -> register -> list -> create -> invoke -> destroy")
    void fullWorkflow() {
        // Search for packages
        ToolResult searchResult = registry.execute(new ToolUse(
            "1", "search_packages", Map.of("pattern", "com.god.**")));
        assertFalse(searchResult.isError());

        // Register com.god.introspect
        ToolResult regResult = registry.execute(new ToolUse(
            "2", "register_package", Map.of("package_name", "com.god.introspect")));
        assertFalse(regResult.isError());

        // List classes
        ToolResult listResult = registry.execute(new ToolUse(
            "3", "list_classes", Map.of("package_name", "com.god.introspect")));
        assertFalse(listResult.isError());
        assertTrue(listResult.content().contains("InstanceRegistry"));

        // Get InstanceRegistry info
        ToolResult infoResult = registry.execute(new ToolUse(
            "4", "get_class_info", Map.of("class_name", "com.god.introspect.InstanceRegistry")));
        assertFalse(infoResult.isError());
        assertTrue(infoResult.content().contains("register"));
        assertTrue(infoResult.content().contains("size"));

        // Create InstanceRegistry instance
        ToolResult createResult = registry.execute(new ToolUse(
            "5", "create_instance", Map.of("class_name", "com.god.introspect.InstanceRegistry")));
        assertFalse(createResult.isError());
        String instanceId = extractInstanceId(createResult.content());

        // Register an object and check size
        ToolResult registerResult = registry.execute(new ToolUse(
            "6", "invoke_method",
            Map.of("instance_id", instanceId, "method_name", "register", "args", java.util.List.of("test-obj"))));
        assertFalse(registerResult.isError());

        // Check size
        ToolResult sizeResult = registry.execute(new ToolUse(
            "7", "invoke_method",
            Map.of("instance_id", instanceId, "method_name", "size")));
        assertFalse(sizeResult.isError());
        assertEquals("1", sizeResult.content());

        // Destroy instance
        ToolResult destroyResult = registry.execute(new ToolUse(
            "8", "destroy_instance", Map.of("instance_id", instanceId)));
        assertFalse(destroyResult.isError());
    }

    private String extractInstanceId(String json) {
        // Simple extraction from {"instance_id":"inst_xxxxx"}
        int start = json.indexOf("inst_");
        int end = json.indexOf("\"", start);
        return json.substring(start, end);
    }
}
