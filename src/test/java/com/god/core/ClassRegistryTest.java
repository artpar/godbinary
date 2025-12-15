package com.god.core;

import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ClassRegistry Tests")
class ClassRegistryTest {

    private DefaultClassRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new DefaultClassRegistry();
    }

    @Test
    @DisplayName("Register and retrieve created class")
    void registerAndRetrieveCreatedClass() {
        byte[] bytecode = new byte[]{1, 2, 3, 4};
        String source = "class Test {}";
        CompilationUnit ast = StaticJavaParser.parse(source);

        registry.registerCreated("com.test.Test", bytecode, source, ast);

        assertTrue(registry.contains("com.test.Test"));
        assertTrue(registry.isCreatedByGod("com.test.Test"));
        assertFalse(registry.isModifiedByGod("com.test.Test"));

        var entry = registry.get("com.test.Test");
        assertTrue(entry.isPresent());
        assertEquals("com.test.Test", entry.get().name());
        assertEquals(ClassOrigin.CREATED, entry.get().origin());
        assertArrayEquals(bytecode, entry.get().bytecode());
        assertEquals(source, entry.get().sourceText());
        assertNotNull(entry.get().ast());
    }

    @Test
    @DisplayName("Register built-in class")
    void registerBuiltInClass() {
        byte[] bytecode = new byte[]{5, 6, 7, 8};

        registry.registerBuiltIn("java.lang.String", bytecode);

        assertTrue(registry.contains("java.lang.String"));
        assertFalse(registry.isCreatedByGod("java.lang.String"));
        assertFalse(registry.isModifiedByGod("java.lang.String"));

        var entry = registry.get("java.lang.String");
        assertTrue(entry.isPresent());
        assertEquals(ClassOrigin.BUILT_IN, entry.get().origin());
    }

    @Test
    @DisplayName("Modifying built-in class changes origin to MODIFIED")
    void modifyingBuiltInChangesOrigin() {
        registry.registerBuiltIn("com.test.Original", new byte[]{1});

        registry.registerModified("com.test.Original", new byte[]{2}, "modified", null);

        assertTrue(registry.isModifiedByGod("com.test.Original"));
        var entry = registry.get("com.test.Original");
        assertEquals(ClassOrigin.MODIFIED, entry.get().origin());
    }

    @Test
    @DisplayName("Snapshot captures all entries")
    void snapshotCapturesAllEntries() {
        registry.registerCreated("Created1", new byte[]{1}, "class Created1 {}", null);
        registry.registerCreated("Created2", new byte[]{2}, "class Created2 {}", null);
        registry.registerBuiltIn("BuiltIn1", new byte[]{3});
        registry.registerModified("Modified1", new byte[]{4}, "class Modified1 {}", null);

        RegistrySnapshot snapshot = registry.snapshot();

        assertEquals(4, snapshot.size());
        assertEquals(2, snapshot.createdClasses().size());
        assertTrue(snapshot.createdClasses().contains("Created1"));
        assertTrue(snapshot.createdClasses().contains("Created2"));
    }

    @Test
    @DisplayName("Incremental snapshot returns empty when no changes")
    void incrementalSnapshotEmptyWhenNoChanges() {
        registry.registerCreated("Test", new byte[]{1}, "class Test {}", null);
        long hash = registry.currentHash();

        RegistrySnapshot delta = registry.snapshotSince(hash);

        assertEquals(0, delta.size());
    }

    @Test
    @DisplayName("Incremental snapshot returns full when changes exist")
    void incrementalSnapshotFullWhenChanges() {
        registry.registerCreated("Test1", new byte[]{1}, "", null);
        long hash = registry.currentHash();

        registry.registerCreated("Test2", new byte[]{2}, "", null);

        RegistrySnapshot delta = registry.snapshotSince(hash);

        assertEquals(2, delta.size());
    }

    @Test
    @DisplayName("Get source returns empty for missing class")
    void getSourceReturnsEmptyForMissing() {
        assertTrue(registry.getSource("nonexistent").isEmpty());
    }

    @Test
    @DisplayName("Get AST returns parsed compilation unit")
    void getAstReturnsParsedUnit() {
        String source = "package com.test; class Hello { void greet() {} }";
        CompilationUnit ast = StaticJavaParser.parse(source);

        registry.registerCreated("com.test.Hello", new byte[]{1}, source, ast);

        var retrievedAst = registry.getAST("com.test.Hello");
        assertTrue(retrievedAst.isPresent());
        assertTrue(retrievedAst.get().findFirst(com.github.javaparser.ast.body.ClassOrInterfaceDeclaration.class).isPresent());
    }

    @Test
    @DisplayName("Clear removes all entries")
    void clearRemovesAllEntries() {
        registry.registerCreated("Test1", new byte[]{1}, "", null);
        registry.registerCreated("Test2", new byte[]{2}, "", null);

        registry.clear();

        assertEquals(0, registry.size());
        assertFalse(registry.contains("Test1"));
        assertFalse(registry.contains("Test2"));
    }

    @Test
    @DisplayName("Content hash is computed correctly")
    void contentHashIsComputed() {
        byte[] bytecode1 = new byte[]{1, 2, 3};
        byte[] bytecode2 = new byte[]{4, 5, 6};

        long hash1 = ClassEntry.computeHash(bytecode1);
        long hash2 = ClassEntry.computeHash(bytecode2);

        assertNotEquals(hash1, hash2);
        assertEquals(hash1, ClassEntry.computeHash(bytecode1)); // Deterministic
    }

    @Test
    @DisplayName("ClassEntry builder works correctly")
    void classEntryBuilderWorks() {
        ClassEntry entry = ClassEntry.builder("com.test.Example")
            .bytecode(new byte[]{1, 2, 3})
            .sourceText("class Example {}")
            .origin(ClassOrigin.CREATED)
            .build();

        assertEquals("com.test.Example", entry.name());
        assertTrue(entry.hasSource());
        assertFalse(entry.hasAST());
        assertEquals(ClassOrigin.CREATED, entry.origin());
    }

    @Test
    @DisplayName("Snapshot summary formats correctly")
    void snapshotSummaryFormats() {
        registry.registerCreated("Created1", new byte[]{1}, "", null);
        registry.registerModified("Modified1", new byte[]{2}, "", null);

        RegistrySnapshot snapshot = registry.snapshot();
        String summary = snapshot.toSummary();

        assertTrue(summary.contains("Registry Snapshot"));
        assertTrue(summary.contains("Created1"));
        assertTrue(summary.contains("Modified1"));
    }
}
