# GOD Binary

A self-modifying, LLM-powered autonomous Java program that bootstraps itself into existence, decides its own purpose, and evolves at runtime.

## Overview

GOD Binary is an experimental system that combines:
- **Runtime bytecode modification** using Java Instrumentation API and ByteBuddy
- **LLM reasoning** (Claude) to decide what modifications to make
- **Autonomous evolution** - the program observes itself and decides how to grow

The system starts as a blank slate with no capabilities. An LLM analyzes the current state, proposes modifications (new classes, methods, fields), and the system compiles and hot-deploys them at runtime.

## Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                         GOD Binary                               │
├─────────────────────────────────────────────────────────────────┤
│                                                                  │
│  ┌──────────┐    ┌──────────┐    ┌──────────┐    ┌──────────┐  │
│  │Introspector│──▶│  Cortex  │──▶│ Modifier │──▶│  Memory  │  │
│  │ (observe) │    │  (LLM)   │    │ (apply)  │    │ (learn)  │  │
│  └──────────┘    └──────────┘    └──────────┘    └──────────┘  │
│        │                                               │        │
│        └───────────────────────────────────────────────┘        │
│                         feedback loop                            │
│                                                                  │
│  ┌──────────────────────────────────────────────────────────┐   │
│  │                    RuntimeObserver                        │   │
│  │              (console output & file-based control)        │   │
│  └──────────────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────────────┘
```

### Core Components

| Component | Purpose |
|-----------|---------|
| **GodRuntime** | Main loop orchestrating observe → reason → modify cycle |
| **Introspector** | Captures system snapshot (classes, methods, metrics) |
| **Cortex** | LLM interface that reasons about state and proposes changes |
| **Modifier** | Compiles Java source, applies bytecode modifications |
| **Memory** | Stores outcomes for learning from successes/failures |
| **Store** | Persists patches to disk for recovery |
| **ConsoleObserver** | Colorful output with file-based control |

## Requirements

- **JDK 21+** (required for compilation and runtime)
- **Anthropic API key** for Claude access
- **Gradle** (wrapper included)

## Quick Start

1. **Set API Key**
   ```bash
   export ANTHROPIC_API_KEY=your-api-key
   ```

2. **Configure** (optional - edit `config/god.yaml`)
   ```yaml
   llm:
     provider: anthropic
     model: claude-sonnet-4-20250514

   runtime:
     idle_interval_ms: 5000
     interactive: true

   safety:
     protected_classes:
       - com.god.Runtime
       - com.god.Memory
   ```

3. **Run**
   ```bash
   ./gradlew run
   ```

4. **Control** (in another terminal)
   ```bash
   # Continue to next iteration
   echo "c" > data/god-control

   # Stop the program
   echo "q" > data/god-control
   ```

## How It Works

### The Loop

Each iteration:
1. **Snapshot** - Introspector captures current state (classes, methods, heap usage)
2. **Reason** - Cortex sends snapshot to LLM, receives a proposal (or WAIT)
3. **Compile** - Modifier compiles proposed Java code to bytecode
4. **Sandbox** - Tests the patch in an isolated ClassLoader
5. **Deploy** - Hot-swaps the bytecode into the running JVM
6. **Learn** - Memory records success/failure for future decisions

### Modification Types

| Type | Description |
|------|-------------|
| `ADD_CLASS` | Create entirely new class with package, imports, nested types |
| `ADD_METHOD` | Add a method to existing class (method body only) |
| `REPLACE_METHOD` | Replace method implementation (method body only) |
| `ADD_FIELD` | Add field to existing class |
| `DELETE` | Remove method or field |

### JVM Limitations

The Java Instrumentation API has strict constraints:

- **Cannot add nested types** to loaded classes (records, inner classes)
- **Cannot change class structure** (add fields after loading requires restart)
- **Cannot modify lambdas** - replacing a method can't change its lambda structure
- **Workaround**: Create new top-level classes instead of modifying existing ones

The LLM is informed of these limitations and learns to work within them.

## Console Output

```
╔══════════════════════════════════════════════════════════════════╗
║                    GOD BINARY - Iteration 3                       ║
╚══════════════════════════════════════════════════════════════════╝

📸 SNAPSHOT CAPTURED
   Classes: 14 (3 created) | Capabilities: 22 | Heap: 63MB
   History: 3 success, 1 failures

🧠 LLM THINKING... done

🧠 LLM RESPONSE:
─────────────────────────────────────────────────────────────────
   Looking at my current state, I have FileSystemExplorer...
   I should create a PathInfo data structure...
─────────────────────────────────────────────────────────────────

📝 PROPOSAL: ADD_CLASS
   Target: com.god.data.PathInfo
   Reason: Creating PathInfo record to support file exploration

⚙️  COMPILING com.god.data.PathInfo... ✓
🧪 SANDBOX TESTING... ✓ PASSED
🚀 LIVE DEPLOYING... ✓ SUCCESS (2ms)

⏸️  WAITING FOR CONTROL
   Write to data/god-control:
   • 'c' or 'continue' to proceed
   • 'q' or 'quit' to stop
```

## Project Structure

```
selfmodify/
├── src/main/java/com/god/
│   ├── GodBinary.java       # Entry point
│   ├── GodRuntime.java      # Main loop
│   ├── Config.java          # Configuration loading
│   ├── Cortex.java          # LLM interface
│   ├── Introspector.java    # System observation
│   ├── Modifier.java        # Bytecode manipulation
│   ├── Memory.java          # Learning from outcomes
│   ├── Store.java           # Patch persistence
│   ├── RuntimeObserver.java # Observer interface
│   ├── ConsoleObserver.java # Console implementation
│   └── data/                # Data records
│       ├── Snapshot.java
│       ├── Proposal.java
│       ├── Patch.java
│       └── Outcome.java
├── agent/                   # Java agent for instrumentation
├── config/
│   └── god.yaml            # Configuration file
├── data/                   # Runtime data
│   ├── god-control         # Control file (created at runtime)
│   └── patches/            # Stored patches
└── build.gradle
```

## Key Technical Details

### Dynamic ClassLoader

All dynamically created classes share a single persistent `DynamicClassLoader`:
- Classes can reference each other
- Avoids `ClassNotFoundException` across separate loaders
- Parent is the application ClassLoader

### Source Code Storage

The system stores original source code for created classes:
- Enables `REPLACE_METHOD` on dynamically created classes
- Decompiled bytecode lacks imports/context
- Stored in `Modifier.classSourceCode` map

### Compilation

Java source is compiled at runtime using `javax.tools.JavaCompiler`:
- Classpath includes both system classes and temp directory
- Previously compiled classes are available for imports
- Compiled `.class` files stored in temp directory

### Hot-Swap

Class redefinition uses `java.lang.instrument.Instrumentation`:
- Requires `-javaagent` (handled by ByteBuddy agent)
- Only method body changes allowed for loaded classes
- New classes use the dynamic ClassLoader

## Configuration Reference

```yaml
llm:
  provider: anthropic           # LLM provider
  api_key: ${ANTHROPIC_API_KEY} # Or set directly
  model: claude-sonnet-4-20250514

runtime:
  idle_interval_ms: 5000        # Delay between iterations
  max_outcomes: 100             # History size for learning
  interactive: true             # Enable file-based control

safety:
  sandbox_timeout_ms: 10000     # Sandbox test timeout
  protected_classes:            # Classes that cannot be modified
    - com.god.GodRuntime
    - com.god.Memory
    - com.god.Store
```

## Troubleshooting

### "No Java compiler available"
Run with JDK, not JRE. The system needs `javax.tools.JavaCompiler`.

### "class redefinition failed: attempted to change NestHost"
The LLM tried to add nested types to a loaded class. It should learn from this failure and create top-level classes instead.

### ClassNotFoundException for created classes
Check that the persistent `DynamicClassLoader` is being used. All dynamic classes must share the same loader.

### Compilation errors referencing created classes
Ensure the temp directory is on the compilation classpath. Check `Modifier.compileSource()`.

## Safety Considerations

This is an experimental system that:
- Executes LLM-generated code
- Modifies itself at runtime
- Has file system access

**Run in an isolated environment.** The `protected_classes` config prevents modification of core components, but generated capabilities have full JVM access.

## License

Experimental research project. Use at your own risk.
