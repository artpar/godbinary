# GOD Binary

> ## ⚠️ WARNING: RUN AT YOUR OWN RISK ⚠️
>
> **This is GOD BINARY, not child's play.**
>
> This system executes LLM-generated code with **full JVM access**, **no sandboxing**, and **no restrictions**. It can:
> - Execute arbitrary shell commands
> - Read/write any file on your system
> - Make network requests anywhere
> - Modify its own code at runtime
> - Do literally anything a Java program can do
>
> **DO NOT run this on a production machine or with sensitive data accessible.**
>
> You have been warned. Proceed at your own risk.

---

A self-modifying, LLM-powered autonomous Java program that can compile, deploy, and hot-swap code at runtime.

## Overview

GOD Binary is a system that combines:
- **Runtime bytecode compilation** using Eclipse Compiler for Java (ECJ)
- **Hot-swap deployment** using ByteBuddy and Java Instrumentation API
- **LLM reasoning** (Claude) to decide what code to create/modify
- **Session persistence** with SQLite for multi-turn conversations

The system can create new classes, modify existing ones (within JVM constraints), and introspect the running codebase - all at runtime.

## Agent Behavior

GOD Binary is mission-driven: **"Capture the world."**

The agent interprets this autonomously. On each turn it:
1. Reads its identity/goals from `data/god/` (if they exist)
2. Decides what to build or explore
3. Compiles and deploys new Java classes
4. Documents conquests and plans next moves

Example first-run behavior:
- Creates `identity.json` and `goals.json`
- Builds reconnaissance tools (`com.god.recon.SystemMapper`)
- Maps the host environment (OS, memory, network, filesystem)
- Documents findings in `data/god/intelligence/`

The agent uses its existing tools creatively - no special "autonomy code" needed.

## Architecture

```
┌─────────────────────────────────────────────────────────────────────┐
│                         GOD Binary                                  │
├─────────────────────────────────────────────────────────────────────┤
│                                                                     │
│  ┌─────────────┐    ┌───────────────┐    ┌─────────────────────┐   │
│  │   CLI/UI    │───▶│ SingleTurnRun │───▶│   Flat Tool Loop    │   │
│  │ (GodBinary) │    │    ner        │    │ (LLM + Tools indep) │   │
│  └─────────────┘    └───────────────┘    └──────────┬──────────┘   │
│                                                      │              │
│  ┌──────────────────────────────────────────────────┴──────────────┤
│  │                         TOOLS                                    │
│  │                                                                  │
│  │  IntrospectorTools          SelfModificationTools                │
│  │  ├── search_packages        ├── compile_code                     │
│  │  ├── list_classes           ├── deploy_class                     │
│  │  ├── describe_class         ├── read_file                        │
│  │  ├── list_instances         ├── write_file                       │
│  │  └── invoke_method          └── list_compiled_classes            │
│  │                                                                  │
│  ├──────────────────────────────────────────────────────────────────┤
│  │                       CORE ENGINE                                │
│  │                                                                  │
│  │  ┌──────────┐   ┌──────────┐   ┌──────────┐   ┌───────────┐     │
│  │  │ Compiler │──▶│ Deployer │──▶│Introspect│◀──│ Instance  │     │
│  │  │  (ECJ)   │   │(ByteBuddy│   │   or     │   │ Registry  │     │
│  │  └──────────┘   └──────────┘   └──────────┘   └───────────┘     │
│  │                                                                  │
│  ├──────────────────────────────────────────────────────────────────┤
│  │                    SESSION PERSISTENCE                           │
│  │                                                                  │
│  │  data/sessions/my-session/                                       │
│  │  ├── session.db     (SQLite: messages, classes, tokens)          │
│  │  ├── classes/       (.class files on disk)                       │
│  │  └── sources/       (.java files on disk)                        │
│  └──────────────────────────────────────────────────────────────────┘
└─────────────────────────────────────────────────────────────────────┘
```

### Core Components

| Component | Purpose |
|-----------|---------|
| **GodBinary** | Main entry point and CLI |
| **SingleTurnRunner** | Executes one conversation turn with tool loop |
| **Compiler** | Compiles Java source to bytecode using ECJ |
| **Deployer** | Deploys bytecode to JVM (define new or redefine existing) |
| **Introspector** | Discovers packages, classes, methods in runtime |
| **InstanceRegistry** | Tracks live object instances for method invocation |
| **SQLiteSessionStore** | Persists sessions to folders with SQLite + files |

## Requirements

- **JDK 21+** (required for compilation and runtime)
- **Anthropic API key** for Claude access
- **Gradle** (wrapper included)

## Quick Start

1. **Set API Key**
   ```bash
   export ANTHROPIC_API_KEY=your-api-key
   ```

2. **Build**
   ```bash
   ./gradlew build
   ```

3. **Run Tests**
   ```bash
   ./gradlew test
   ```

4. **Run**
   ```bash
   # Each run creates a new timestamped session
   ./gradlew run --args="'Create a Counter class with increment and getCount methods'"

   # Use named session for continuity
   ./gradlew run --args="-s mysession 'Continue building'"
   ```

## CLI Usage

```bash
./gradlew run --args="[options] <prompt>"

Options:
  -s, --session <name>   Use named session (default: timestamp-based)
  -l, --list             List all sessions
  -h, --help             Show help
  --clear                Clear session history before running
```

By default, each run creates a new session like `session-20251216-014431`. Use `-s` for persistent sessions across runs.

## Session Management

Each session is stored as a folder:

```
data/sessions/
└── my-session/
    ├── session.db      # SQLite database
    │   ├── messages    # Conversation history
    │   ├── classes     # Bytecode + source (also on disk)
    │   └── tokens      # Usage tracking
    ├── classes/        # .class files
    │   └── com/example/Counter.class
    └── sources/        # .java files
        └── com/example/Counter.java
```

### Multi-Turn Workflow

```
Generation 1:
  User: "Create a Counter class"
  LLM:  compile_code → deploy_class
  → Session saved with Counter.class + Counter.java

Generation 2:
  User: "Add a reset() method"
  LLM:  Loads existing Counter, hot-swaps new version
  → Existing Counter instances get new behavior!

Generation 3:
  User: "What's the current count?"
  LLM:  invoke_method on tracked instance
  → Returns live runtime value
```

### Context Management (Checkpoints)

Long sessions are automatically summarized to prevent token overflow:

- Every 20 messages, a checkpoint is created
- Previous messages are summarized via LLM
- New context = summary + recent messages
- Full history stays in DB for reference

Configure in `config/god.yaml`:
```yaml
checkpoint:
  enabled: true
  threshold: 20  # messages before checkpoint
```

## Available Tools

| Tool | Description |
|------|-------------|
| `search_packages` | Search packages with glob patterns (`com.god.**`) |
| `list_classes` | List all classes in a registered package |
| `describe_class` | Get detailed class info (fields, methods, constructors) |
| `list_instances` | List tracked object instances |
| `invoke_method` | Call method on a tracked instance |
| `compile_code` | Compile Java source to bytecode |
| `deploy_class` | Deploy bytecode to JVM (define/redefine) |
| `read_file` | Read file contents |
| `write_file` | Write content to file |
| `list_compiled_classes` | List classes compiled in session |

## JVM Hot-Swap Limitations

The Java Instrumentation API has strict constraints:

| Capability | Supported |
|------------|-----------|
| Change method body | YES |
| Add new method | NO |
| Remove method | NO |
| Add/remove field | NO |
| Change method signature | NO |
| Change class hierarchy | NO |

**Workaround**: For schema changes, create new class versions (`Counter` → `CounterV2`).

## Project Structure

```
selfmodify/
├── src/main/java/com/god/
│   ├── GodBinary.java              # Entry point
│   ├── SingleTurnRunner.java       # Turn executor
│   ├── Config.java                 # Configuration
│   ├── core/
│   │   ├── Compiler.java           # ECJ compilation
│   │   ├── Deployer.java           # ByteBuddy deployment
│   │   ├── CompileResult.java
│   │   └── DeployResult.java
│   ├── introspect/
│   │   ├── Introspector.java       # Class/package discovery
│   │   ├── PackageRegistry.java    # Package tracking (NO BLOCKED)
│   │   ├── InstanceRegistry.java   # Live instance tracking
│   │   ├── IntrospectorTools.java  # Introspection tools
│   │   └── SelfModificationTools.java  # Compile/deploy tools
│   ├── session/
│   │   ├── SQLiteSessionStore.java # Persistence
│   │   ├── Session.java
│   │   ├── Checkpoint.java         # Checkpoint record
│   │   ├── Checkpoints.java        # Checkpoint utilities
│   │   ├── ClassState.java
│   │   └── TokenUsage.java
│   └── llm/
│       ├── AnthropicAdapter.java   # Claude API
│       ├── ToolExecutionLoop.java  # Tool call loop
│       ├── message/                # Message types
│       └── tool/                   # Tool definitions
├── src/test/java/com/god/
│   ├── integration/                # Full lifecycle tests
│   │   ├── CompileDeployIntrospectTest.java
│   │   ├── ClassRedefinitionTest.java
│   │   ├── GenerationsTest.java
│   │   └── PersistenceTest.java
│   └── ...                         # Unit tests
├── agent/                          # ByteBuddy agent
└── KNOWLEDGE_TRANSFER.md           # Detailed documentation
```

## Key Technical Details

### No Package Restrictions

GOD Binary has **full access** to all Java packages:
```java
// PackageRegistry.java
private static final Set<String> DEFAULT_BLOCKED = Set.of();  // Empty!
```

This includes `java.lang.reflect`, `sun.*`, `jdk.internal.*`, etc.

### Shared ClassLoader

All dynamically created classes share a single `DynamicClassLoader`:
- Classes can reference each other
- Loader is child of application ClassLoader
- Introspector uses same loader to see deployed classes

### Dual Persistence

Classes are saved to both SQLite AND disk:
- **SQLite**: Atomic transactions, queries, metadata
- **Disk files**: Human-readable, IDE-compatible, debuggable

## Testing

```bash
# All tests (231 tests)
./gradlew test

# Integration tests only
./gradlew test --tests "com.god.integration.*"

# Specific test
./gradlew test --tests "com.god.integration.ClassRedefinitionTest"
```

## Documentation

- **Quick Reference**: `.claude/CLAUDE.md`
- **Full Documentation**: `KNOWLEDGE_TRANSFER.md`

## Safety Considerations

This system:
- Executes LLM-generated code
- Modifies itself at runtime
- Has full JVM and file system access
- Has no package restrictions

**Run in an isolated environment.**

## License

Experimental research project. Use at your own risk.
