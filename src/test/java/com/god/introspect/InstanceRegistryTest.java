package com.god.introspect;

import org.junit.jupiter.api.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("InstanceRegistry Tests")
class InstanceRegistryTest {

    private InstanceRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new InstanceRegistry();
    }

    @Test
    @DisplayName("Register and retrieve instance")
    void registerAndRetrieve() {
        Object obj = new Object();
        String id = registry.register(obj);

        assertNotNull(id);
        assertTrue(id.startsWith("inst_"));
        assertSame(obj, registry.get(id));
    }

    @Test
    @DisplayName("Destroy removes instance")
    void destroyRemovesInstance() {
        String id = registry.register("test");
        assertTrue(registry.exists(id));

        assertTrue(registry.destroy(id));
        assertFalse(registry.exists(id));
    }

    @Test
    @DisplayName("Destroy calls close on AutoCloseable")
    void destroyCallsClose() {
        TestCloseable closeable = new TestCloseable();
        String id = registry.register(closeable);

        registry.destroy(id);

        assertTrue(closeable.closed);
    }

    @Test
    @DisplayName("Clear removes all instances")
    void clearRemovesAll() {
        registry.register("a");
        registry.register("b");
        registry.register("c");

        assertEquals(3, registry.size());
        registry.clear();
        assertEquals(0, registry.size());
    }

    @Test
    @DisplayName("Max instances limit evicts oldest")
    void maxInstancesEvictsOldest() {
        InstanceRegistry limited = new InstanceRegistry(3);

        String id1 = limited.register("first");
        String id2 = limited.register("second");
        String id3 = limited.register("third");

        assertEquals(3, limited.size());
        assertTrue(limited.exists(id1));

        // Adding fourth should evict first
        String id4 = limited.register("fourth");

        assertEquals(3, limited.size());
        assertFalse(limited.exists(id1), "Oldest instance should be evicted");
        assertTrue(limited.exists(id2));
        assertTrue(limited.exists(id3));
        assertTrue(limited.exists(id4));
    }

    @Test
    @DisplayName("Cleanup removes instances older than duration")
    void cleanupOldInstances() throws InterruptedException {
        String id1 = registry.register("old");
        Thread.sleep(50);
        String id2 = registry.register("new");

        // Cleanup instances older than 25ms
        int removed = registry.cleanupOlderThan(Duration.ofMillis(25));

        assertEquals(1, removed);
        assertFalse(registry.exists(id1));
        assertTrue(registry.exists(id2));
    }

    @Test
    @DisplayName("ListAll returns instances sorted by creation time")
    void listAllSortedByCreation() {
        String id1 = registry.register("first");
        String id2 = registry.register("second");
        String id3 = registry.register("third");

        List<InstanceInfo> list = registry.listAll();

        assertEquals(3, list.size());
        assertEquals(id1, list.get(0).id());
        assertEquals(id2, list.get(1).id());
        assertEquals(id3, list.get(2).id());
    }

    @Test
    @DisplayName("GetInfo returns correct information")
    void getInfoCorrect() {
        String id = registry.register("test");
        InstanceInfo info = registry.getInfo(id);

        assertNotNull(info);
        assertEquals(id, info.id());
        assertEquals("java.lang.String", info.className());
        assertNotNull(info.createdAt());
    }

    @Test
    @DisplayName("Register null throws exception")
    void registerNullThrows() {
        assertThrows(IllegalArgumentException.class, () -> registry.register(null));
    }

    @Test
    @DisplayName("Get non-existent throws exception")
    void getNonExistentThrows() {
        assertThrows(IllegalArgumentException.class, () -> registry.get("nonexistent"));
    }

    @Test
    @DisplayName("GetOrNull returns null for non-existent")
    void getOrNullReturnsNull() {
        assertNull(registry.getOrNull("nonexistent"));
    }

    @Test
    @DisplayName("Unlimited registry has no max")
    void unlimitedRegistryNoMax() {
        // Default constructor = unlimited
        for (int i = 0; i < 100; i++) {
            registry.register(i);
        }
        assertEquals(100, registry.size());
    }

    // Helper class
    private static class TestCloseable implements AutoCloseable {
        boolean closed = false;

        @Override
        public void close() {
            closed = true;
        }
    }
}
