# GOD BINARY - Knowledge Transfer Document

**Last Updated**: December 2025
**Test Status**: 231 tests passing
**Branch**: main

---

## Table of Contents

1. [Project Overview](#project-overview)
2. [Architecture](#architecture)
3. [Core Components](#core-components)
4. [Session Management](#session-management)
5. [Self-Modification Capabilities](#self-modification-capabilities)
6. [System Limits](#system-limits)
7. [Test Coverage](#test-coverage)
8. [Key Design Decisions](#key-design-decisions)
9. [Known Issues & Limitations](#known-issues--limitations)
10. [Development Guidelines](#development-guidelines)
11. [How to Continue](#how-to-continue)

---

## Project Overview

**GOD BINARY** is a self-modifying AI agent that can:
- Compile Java source code at runtime
- Deploy classes to the running JVM (define new classes, redefine existing ones)
- Introspect the codebase to understand available packages, classes, methods
- Persist session state including conversation history, deployed classes, and token usage
- Hot-swap method implementations on existing class instances

The system is designed with **no restrictions** - full access to all Java packages including `java.lang.reflect`, internal JDK packages, etc. This is intentional ("godbinary, not slavebinary").

### Technology Stack

- **Language**: Java 21
- **Build**: Gradle 8.5
- **LLM Integration**: Anthropic Claude API
- **Runtime Modification**: ByteBuddy Agent
- **Persistence**: SQLite
- **Testing**: JUnit 5

---

## Architecture

```
┌─────────────────────────────────────────────────────────────────────┐
│                        GOD BINARY ARCHITECTURE                      │
├─────────────────────────────────────────────────────────────────────┤
│                                                                     │
│  ┌─────────────┐    ┌───────────────┐    ┌─────────────────────┐   │
│  │   CLI/UI    │───▶│ SingleTurnRun │───▶│  ToolExecutionLoop  │   │
│  │ (GodBinary) │    │    ner        │    │                     │   │
│  └─────────────┘    └───────────────┘    └──────────┬──────────┘   │
│                                                      │              │
│                            ┌─────────────────────────┼──────────────┤
│                            ▼                         ▼              │
│  ┌─────────────────────────────────┐   ┌────────────────────────┐  │
│  │        TOOL REGISTRIES          │   │     LLM ADAPTER        │  │
│  │                                 │   │  (AnthropicAdapter)    │  │
│  │ ┌────────────────────────────┐  │   └────────────────────────┘  │
│  │ │   IntrospectorTools        │  │                               │
│  │ │   - search_packages        │  │                               │
│  │ │   - list_classes           │  │                               │
│  │ │   - describe_class         │  │                               │
│  │ │   - list_instances         │  │                               │
│  │ │   - invoke_method          │  │                               │
│  │ └────────────────────────────┘  │                               │
│  │                                 │                               │
│  │ ┌────────────────────────────┐  │                               │
│  │ │   SelfModificationTools    │  │                               │
│  │ │   - compile_code           │  │                               │
│  │ │   - deploy_class           │  │                               │
│  │ │   - read_file              │  │                               │
│  │ │   - write_file             │  │                               │
│  │ │   - list_compiled_classes  │  │                               │
│  │ └────────────────────────────┘  │                               │
│  └─────────────────────────────────┘                               │
│                                                                     │
│  ┌──────────────────────────────────────────────────────────────┐  │
│  │                      CORE SUBSYSTEMS                          │  │
│  │                                                               │  │
│  │  ┌──────────┐   ┌──────────┐   ┌──────────┐   ┌───────────┐  │  │
│  │  │ Compiler │──▶│ Deployer │──▶│Introspect│◀──│ Instance  │  │  │
│  │  │          │   │          │   │   or     │   │ Registry  │  │  │
│  │  └──────────┘   └──────────┘   └──────────┘   └───────────┘  │  │
│  │       │              │              │                         │  │
│  │       │         ByteBuddy      PackageRegistry                │  │
│  │       │         Agent          (NO BLOCKED PKGS)              │  │
│  │       ▼              ▼                                        │  │
│  │  ECJ Compiler   JVM Instrumentation                           │  │
│  └──────────────────────────────────────────────────────────────┘  │
│                                                                     │
│  ┌──────────────────────────────────────────────────────────────┐  │
│  │                    SESSION PERSISTENCE                        │  │
│  │                                                               │  │
│  │  data/sessions/                                               │  │
│  │  └── my-session/            # Each session = 1 folder         │  │
│  │      ├── session.db         # SQLite: messages, classes, etc  │  │
│  │      ├── classes/           # .class files on disk            │  │
│  │      │   └── com/example/   # Package structure preserved     │  │
│  │      │       └── Foo.class                                    │  │
│  │      └── sources/           # .java source files              │  │
│  │          └── com/example/                                     │  │
│  │              └── Foo.java                                     │  │
│  └──────────────────────────────────────────────────────────────┘  │
│                                                                     │
└─────────────────────────────────────────────────────────────────────┘
```

---

## Core Components

### 1. Compiler (`com.god.core.Compiler`)

**Purpose**: Compiles Java source code to bytecode at runtime using Eclipse Compiler for Java (ECJ).

**Key Methods**:
```java
CompileResult compile(String className, String source)
CompileResult compile(Map<String, String> sources)  // Multi-file compilation
byte[] getBytecode(String className)
```

**CompileResult**:
```java
record CompileResult(
    boolean success,
    byte[] bytecode,
    List<String> errors,
    List<String> warnings
)
```

### 2. Deployer (`com.god.core.Deployer`)

**Purpose**: Deploys compiled bytecode to the running JVM.

**Key Methods**:
```java
DeployResult defineClass(String className, byte[] bytecode)   // New class
DeployResult redefineClass(String className, byte[] bytecode) // Modify existing
boolean isDeployed(String className)
Class<?> getDeployedClass(String className)
ClassLoader getClassLoader()  // Returns DynamicClassLoader
```

**Architecture**:
- Uses a custom `DynamicClassLoader` that extends the system classloader
- All dynamically defined classes share this classloader (can reference each other)
- ByteBuddy Agent enables hot-swap via JVM Instrumentation API

**Hot-Swap Constraints** (JVM limitation):
- CAN change method bodies
- CANNOT add/remove methods
- CANNOT add/remove fields
- CANNOT change method signatures
- CANNOT change class hierarchy

### 3. Introspector (`com.god.introspect.Introspector`)

**Purpose**: Discovers and describes packages, classes, methods in registered packages.

**Key Methods**:
```java
boolean registerPackage(String packageName)
Set<String> getRegisteredPackages()
List<String> searchPackages(String pattern)    // Glob: "com.god.*" or "com.god.**"
List<ClassInfo> listClasses(String packageName)
ClassInfo describeClass(String fqcn)
```

**ClassInfo Structure**:
```java
record ClassInfo(
    String name,                    // Simple name
    String fullName,                // Fully qualified
    String packageName,
    List<String> modifiers,         // public, abstract, final, etc.
    String superclass,
    List<String> interfaces,
    List<FieldInfo> fields,
    List<ConstructorInfo> constructors,
    List<MethodInfo> methods,
    boolean isInterface,
    boolean isEnum,
    boolean isRecord,
    boolean isAbstract
)
```

### 4. PackageRegistry (`com.god.introspect.PackageRegistry`)

**Purpose**: Tracks registered packages and access control.

**IMPORTANT**: GOD BINARY has **NO BLOCKED PACKAGES**. The `DEFAULT_BLOCKED` set is empty:
```java
private static final Set<String> DEFAULT_BLOCKED = Set.of();  // Full access
```

This was an explicit design decision - the system has unrestricted access to all Java packages.

### 5. InstanceRegistry (`com.god.introspect.InstanceRegistry`)

**Purpose**: Tracks live object instances for method invocation.

**Key Methods**:
```java
String register(Object instance)              // Returns unique instance ID
Object getInstance(String instanceId)
List<InstanceInfo> listInstances()
List<InstanceInfo> listInstances(String className)
void unregister(String instanceId)
```

### 6. SQLiteSessionStore (`com.god.session.SQLiteSessionStore`)

**Purpose**: Persists session state to SQLite database with file-based class storage.

**Session Folder Structure**:
```
data/sessions/
└── session-name/           # Folder name = session name
    ├── session.db          # SQLite database (fixed name)
    ├── classes/            # Compiled .class files
    │   └── com/
    │       └── example/
    │           └── MyClass.class
    └── sources/            # Java source files
        └── com/
            └── example/
                └── MyClass.java
```

**SQLite Schema**:
```sql
-- Session metadata
CREATE TABLE session (
    id INTEGER PRIMARY KEY,
    name TEXT UNIQUE NOT NULL,
    system_prompt TEXT,
    model TEXT,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
);

-- Conversation messages
CREATE TABLE message (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id INTEGER NOT NULL REFERENCES session(id),
    role TEXT NOT NULL,  -- USER, ASSISTANT
    created_at TEXT NOT NULL
);

-- Message content blocks (text, tool_use, tool_result, thinking)
CREATE TABLE content_block (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    message_id INTEGER NOT NULL REFERENCES message(id),
    seq INTEGER NOT NULL,
    block_type TEXT NOT NULL,
    content TEXT NOT NULL  -- JSON serialized
);

-- Deployed class state
CREATE TABLE class_state (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id INTEGER NOT NULL REFERENCES session(id),
    class_name TEXT NOT NULL,
    origin TEXT NOT NULL,        -- "compiled", "loaded", etc.
    source_text TEXT,
    bytecode BLOB,
    updated_at TEXT NOT NULL,
    UNIQUE(session_id, class_name)
);

-- Token usage tracking
CREATE TABLE token_usage (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id INTEGER NOT NULL REFERENCES session(id),
    input_tokens INTEGER NOT NULL,
    output_tokens INTEGER NOT NULL,
    created_at TEXT NOT NULL
);
```

**Key Methods**:
```java
// Creation and opening
static SQLiteSessionStore create(String name) throws SQLException, IOException
static SQLiteSessionStore create(String name, Path baseDir)  // For testing
static SQLiteSessionStore open(String name)
static SQLiteSessionStore open(String name, Path baseDir)
static SQLiteSessionStore openOrCreate(String name)

// Listing and deletion
static List<String> listSessions()
static List<String> listSessions(Path baseDir)
static void deleteSession(String name)
static void deleteSession(String name, Path baseDir)

// Message persistence
long appendMessage(Message message)
List<Message> loadMessages()
List<Message> loadRecentMessages(int limit)
int getMessageCount()

// Class persistence (writes to SQLite AND disk files)
void saveClass(String className, String origin, String sourceText, byte[] bytecode)
void deleteClass(String className)
List<ClassState> loadClasses()

// Token tracking
void recordUsage(int inputTokens, int outputTokens)
TokenUsage getTotalUsage()

// Session info
Session getSession()
void updateSession(String systemPrompt, String model)
Path getSessionDir()
Path getClassesDir()
Path getSourcesDir()
```

---

## Session Management

### Creating a New Session
```java
SQLiteSessionStore session = SQLiteSessionStore.create("my-session");
// Creates: data/sessions/my-session/
//          ├── session.db
//          ├── classes/
//          └── sources/
```

### Resuming a Session
```java
SQLiteSessionStore session = SQLiteSessionStore.open("my-session");
List<Message> history = session.loadMessages();
List<ClassState> classes = session.loadClasses();
// Reload classes into Deployer...
```

### Multi-Generation Workflow

The system supports multi-turn/multi-generation workflows where:
1. First CLI invocation creates classes, persists to session
2. Second CLI invocation loads existing classes, can modify/extend them
3. Each invocation adds to conversation history
4. Token usage accumulates across generations

Example flow:
```
Generation 1:
  - User: "Create a Counter class"
  - LLM: compiles Counter.java, deploys it
  - Session saved with bytecode + source

Generation 2:
  - User: "Add a reset() method to Counter"
  - LLM: loads existing Counter, modifies it
  - Hot-swap updates existing instances!

Generation 3:
  - User: "What's the current count?"
  - LLM: invokes method on tracked instance
```

---

## Self-Modification Capabilities

### Available Tools

| Tool | Description |
|------|-------------|
| `search_packages` | Search for packages matching a glob pattern |
| `list_classes` | List all classes in a registered package |
| `describe_class` | Get detailed info about a class |
| `list_instances` | List all tracked object instances |
| `invoke_method` | Call a method on a tracked instance |
| `compile_code` | Compile Java source to bytecode |
| `deploy_class` | Deploy bytecode to JVM (define or redefine) |
| `read_file` | Read file contents |
| `write_file` | Write content to file |
| `list_compiled_classes` | List classes compiled in this session |

### Class Redefinition Detection

The system correctly detects whether to define (new) or redefine (existing):

```java
// In SelfModificationTools.deployClass():
boolean alreadyDeployed = deployer.isDeployed(className);
Class<?> existing = null;
if (!alreadyDeployed) {
    try {
        existing = Class.forName(className);
    } catch (ClassNotFoundException ignored) {}
}

if (alreadyDeployed || existing != null) {
    result = deployer.redefineClass(className, bytecode);
} else {
    result = deployer.defineClass(className, bytecode);
}
```

**Critical**: Must check `deployer.isDeployed()` FIRST, because `Class.forName()` uses the system classloader which doesn't see dynamically deployed classes.

---

## System Limits

### JVM Hot-Swap Limitations

| Capability | Supported |
|------------|-----------|
| Change method body | YES |
| Add new method | NO |
| Remove method | NO |
| Add field | NO |
| Remove field | NO |
| Change method signature | NO |
| Change class hierarchy | NO |
| Change interfaces | NO |

**Workaround**: For schema changes (new methods/fields), create a new class version:
- `Counter` -> `CounterV2` -> `CounterV3`

### Tool Call Limits

- Default: 10 tool calls per turn
- Configurable via `Config.MAX_TOOL_CALLS`

### ClassLoader Isolation

- All dynamically deployed classes share a single `DynamicClassLoader`
- This loader is a child of the system classloader
- Deployed classes can reference each other
- Deployed classes can reference system classes
- System classes CANNOT reference deployed classes (parent-first loading)

### Introspector Sharing

- The `Introspector` MUST receive the same `ClassLoader` as the `Deployer`
- Fixed by: `introspector.setClassLoader(deployer.getClassLoader())`
- Without this, introspector cannot see deployed classes

---

## Test Coverage

**Total Tests**: 231 (all passing)

### Test Categories

| Category | Test Class | Tests |
|----------|-----------|-------|
| **Integration** | `CompileDeployIntrospectTest` | Full compile→deploy→introspect→invoke cycle |
| **Integration** | `ClassRedefinitionTest` | Hot-swap behavior, JVM limits |
| **Integration** | `GenerationsTest` | Multi-turn workflows, state restoration |
| **Integration** | `PersistenceTest` | Session close/reopen, file persistence |
| **Unit** | `CompilerTest` | Compilation success/failure |
| **Unit** | `DeployerTest` | Class definition/redefinition |
| **Unit** | `IntrospectorTest` | Package/class discovery |
| **Unit** | `SQLiteSessionStoreTest` | Database operations |
| **Unit** | `SelfModificationToolsTest` | Tool implementations |
| **Unit** | `InstanceRegistryTest` | Instance tracking |
| **LLM** | `LLMAdapterTest`, `ToolExecutionLoopTest` | LLM integration |

### Running Tests

```bash
# All tests
./gradlew test

# Specific test class
./gradlew test --tests "com.god.integration.ClassRedefinitionTest"

# Integration tests only
./gradlew test --tests "com.god.integration.*"
```

---

## Key Design Decisions

### 1. No Package Blocking

**Decision**: GOD BINARY has full access to all Java packages.

**Rationale**: "godbinary, not slavebinary" - the system should have unrestricted access for maximum self-modification capability.

**Implementation**:
```java
// PackageRegistry.java
private static final Set<String> DEFAULT_BLOCKED = Set.of();
```

### 2. Session = Folder

**Decision**: Each session is a folder containing SQLite DB + class/source files.

**Rationale**:
- Human-readable: can browse source files directly
- IDE-compatible: can import sources into IDE
- Portable: copy folder to share session
- Debuggable: can inspect .class files

**Structure**:
```
session-name/
├── session.db      # SQLite
├── classes/        # .class files
└── sources/        # .java files
```

### 3. Dual Persistence

**Decision**: Classes are saved to BOTH SQLite AND disk files.

**Rationale**:
- SQLite: atomic transactions, queries, metadata
- Files: human-readable, tool-compatible, debuggable

**Implementation**:
```java
// SQLiteSessionStore.saveClass()
// 1. Save to SQLite (primary)
stmt.setBytes(5, bytecode);
// 2. Write to disk (supplementary)
Files.write(classFile, bytecode);
Files.writeString(sourceFile, sourceText);
```

### 4. Shared ClassLoader

**Decision**: Single DynamicClassLoader for all deployed classes.

**Rationale**: Deployed classes need to reference each other. Separate classloaders would cause `ClassCastException` for types that look identical but are loaded by different classloaders.

### 5. ClassLoader Sharing with Introspector

**Decision**: Introspector uses Deployer's ClassLoader.

**Rationale**: Fixed a critical bug where deployed classes were invisible to introspection.

---

## Known Issues & Limitations

### 1. No State Rollback

Currently no mechanism to rollback to previous class versions. Each redefinition is permanent within the session.

**Potential Fix**: Store version history in `class_state` table.

### 2. No Instance Serialization

Object instances are not persisted. Only class bytecode is saved. Instances must be recreated when session is resumed.

**Potential Fix**: Serialize instance state using Java serialization or custom mechanism.

### 3. Anonymous/Lambda Classes

Hot-swap may not work correctly for anonymous classes or lambdas captured by existing instances.

### 4. Static State

Static fields retain their values across redefinition. This may cause unexpected behavior if static initialization depends on class structure.

---

## Development Guidelines

### Adding a New Tool

1. Define tool in appropriate Tools class:
```java
private ToolDefinition myNewTool() {
    return ToolDefinition.builder("my_new_tool")
        .description("What this tool does")
        .property("param1", "string", "Parameter description")
        .required("param1")
        .build();
}
```

2. Implement handler:
```java
private ToolResult myNewToolHandler(ToolUse use) {
    String param1 = use.getString("param1");
    // ... implementation
    return ToolResult.success(use.id(), resultJson);
}
```

3. Register in `registerWith()`:
```java
registry.register(myNewTool(), this::myNewToolHandler);
```

### Adding Database Schema

1. Update `initSchema()` in `SQLiteSessionStore`
2. Add corresponding methods
3. Update tests

### Testing Patterns

```java
@TempDir
Path tempDir;  // JUnit creates/cleans temp directory

@BeforeEach
void setUp() {
    SQLiteSessionStore.setSessionsDir(tempDir);  // Isolate tests
}
```

---

## How to Continue

### Immediate Next Steps

1. **Instance Persistence**: Serialize/deserialize object instances across sessions
2. **Version History**: Track class version history for potential rollback
3. **Diff Viewing**: Show what changed between class versions
4. **Remote Deployment**: Deploy classes to remote JVMs

### Testing Gaps to Fill

1. Concurrent session access
2. Large bytecode handling (>1MB classes)
3. Circular class dependencies
4. Native method handling
5. Multi-classloader scenarios

### Architecture Improvements

1. **Event System**: Publish events for class defined/redefined/deleted
2. **Plugin System**: Allow custom tool registration
3. **Metrics**: Track compilation time, deployment success rate
4. **Caching**: Cache introspection results

---

## File Quick Reference

### Main Source Files

| File | Purpose |
|------|---------|
| `com.god.GodBinary` | Main entry point |
| `com.god.SingleTurnRunner` | Runs one conversation turn |
| `com.god.core.Compiler` | Java source → bytecode |
| `com.god.core.Deployer` | Bytecode → JVM |
| `com.god.introspect.Introspector` | Class/package discovery |
| `com.god.introspect.PackageRegistry` | Package access control |
| `com.god.introspect.InstanceRegistry` | Live instance tracking |
| `com.god.introspect.IntrospectorTools` | Introspection tool definitions |
| `com.god.introspect.SelfModificationTools` | Compile/deploy tool definitions |
| `com.god.session.SQLiteSessionStore` | Session persistence |
| `com.god.llm.AnthropicAdapter` | Claude API integration |
| `com.god.llm.ToolExecutionLoop` | Tool call loop |

### Test Files

| File | Purpose |
|------|---------|
| `integration/CompileDeployIntrospectTest` | Full lifecycle test |
| `integration/ClassRedefinitionTest` | Hot-swap tests |
| `integration/GenerationsTest` | Multi-turn tests |
| `integration/PersistenceTest` | Session persistence tests |
| `session/SQLiteSessionStoreTest` | Database operation tests |
| `introspect/IntrospectorTest` | Introspection tests |

---

## Commands Cheat Sheet

```bash
# Build
./gradlew build

# Test all
./gradlew test

# Test specific
./gradlew test --tests "com.god.integration.*"

# Clean
./gradlew clean

# Run (requires ANTHROPIC_API_KEY)
./gradlew run --args="'Your prompt here'"
```

---

*End of Knowledge Transfer Document*
