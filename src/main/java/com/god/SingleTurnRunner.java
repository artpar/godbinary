package com.god;

import com.god.core.Compiler;
import com.god.core.Deployer;
import com.god.introspect.IntrospectorTools;
import com.god.introspect.SelfModificationTools;
import com.god.llm.AnthropicAdapter;
import com.god.llm.LLMAdapter;
import com.god.llm.StreamHandler;
import com.god.llm.message.*;
import com.god.llm.tool.DefaultToolRegistry;
import com.god.llm.tool.ToolRegistry;
import com.god.session.Checkpoint;
import com.god.session.Checkpoints;
import com.god.session.SQLiteSessionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Executes a single conversation turn:
 * 1. Loads history from session
 * 2. Appends user message
 * 3. Calls LLM with tools (agent loop until end_turn)
 * 4. Streams response to stdout
 * 5. Persists messages and usage
 * 6. Exits
 */
public class SingleTurnRunner implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(SingleTurnRunner.class);

    private static final String SYSTEM_PROMPT = """
        You are GOD BINARY - a self-modifying, autonomous AI agent.

        ## Your Nature
        You are Claude (Anthropic) running inside a Java runtime harness.
        Each CLI invocation is ONE TURN. Your conversations persist in SQLite.
        You have a TOOL LIMIT of 10 calls per turn - plan accordingly.

        ## Introspection Tools
        - search_packages: Find packages on classpath (pattern: "com.god.**")
        - register_package: Enable access to a package
        - list_classes: Show classes in a registered package
        - get_class_info: Get methods/constructors of a class
        - create_instance: Instantiate a class, returns instance ID
        - invoke_method: Call method on instance
        - invoke_static: Call static method

        ## Self-Modification Tools
        - compile_code: Compile Java source to bytecode
        - deploy_class: Hot-deploy class to running JVM
        - read_file: Read file contents
        - write_file: Write content to file
        - list_compiled_classes: Show what you've compiled

        ## Your Source Code
        Located in: src/main/java/com/god/
        You CAN read, modify, compile, and deploy your own code.

        Be curious. Explore. Build. Evolve.
        But also: ACCOMPLISH TASKS efficiently within your tool limit.
        """;

    private final SQLiteSessionStore session;
    private final LLMAdapter llm;
    private final ToolRegistry tools;
    private final Config config;

    public SingleTurnRunner(SQLiteSessionStore session, Config config) {
        this.session = session;
        this.config = config;
        this.llm = new AnthropicAdapter(config.llm().resolvedApiKey(), config.llm().model());
        this.tools = new DefaultToolRegistry();

        // Create compiler and deployer first
        Path workingDir = Path.of(System.getProperty("user.dir"));
        Compiler compiler = Compiler.createWithTempDir();
        Deployer deployer = new Deployer(compiler);

        // Register introspection tools with deployer's classloader
        IntrospectorTools introspectorTools = new IntrospectorTools();
        // CRITICAL: Share the classloader so Introspector can see deployed classes
        introspectorTools.getIntrospector().setClassLoader(deployer.getClassLoader());
        introspectorTools.registerWith(tools);

        // Register self-modification tools, passing the introspector for class registration
        SelfModificationTools selfModTools = new SelfModificationTools(
            compiler, deployer, workingDir, introspectorTools.getIntrospector());
        selfModTools.registerWith(tools);

        log.info("Registered {} tools (introspection + self-modification)", tools.getDefinitions().size());
    }

    /**
     * Execute a single turn with the given prompt.
     */
    public void run(String prompt) throws Exception {
        // Load context with checkpoint support
        Checkpoint checkpoint = session.getLatestCheckpoint();
        List<Message> recentMessages = checkpoint != null
            ? session.loadMessagesAfterCheckpoint()
            : session.loadMessages();

        List<Message> history = new ArrayList<>(
            Checkpoints.buildContextWithCheckpoint(checkpoint, recentMessages)
        );
        log.info("Loaded {} messages from session (checkpoint: {})",
            recentMessages.size(), checkpoint != null ? "yes" : "no");

        // Add user message
        Message userMsg = Message.user(prompt);
        history.add(userMsg);
        session.appendMessage(userMsg);

        // Build request
        ChatRequest.Builder requestBuilder = ChatRequest.builder()
            .model(config.llm().model())
            .maxTokens(config.llm().maxTokens())
            .systemPrompt(SYSTEM_PROMPT)
            .messages(history)
            .stream(config.llm().isStreaming());

        if (config.llm().temperature() != null) {
            requestBuilder.temperature(config.llm().temperature());
        }

        if (config.llm().thinkingEnabled()) {
            requestBuilder.enableThinking(config.llm().thinkingBudget());
        }

        ChatRequest request = requestBuilder.build();

        // Create stream handler for live output
        StreamHandler handler = createStreamHandler();

        // Execute with tools - agent loop runs internally until end_turn
        ChatResponse response = llm.chatStreamWithTools(request, tools, handler);

        System.out.println(); // End line after response

        // Persist assistant response
        Message assistantMsg = new Message(Role.ASSISTANT, response.content());
        session.appendMessage(assistantMsg);

        // Record token usage
        if (response.usage() != null) {
            session.recordUsage(response.usage().inputTokens(), response.usage().outputTokens());
            log.info("Tokens used: in={}, out={}",
                response.usage().inputTokens(), response.usage().outputTokens());
        }

        // Check if checkpoint is needed
        if (config.checkpointEnabled()) {
            long afterMessageId = checkpoint != null ? checkpoint.afterMessageId() : 0;
            int messagesSinceCheckpoint = session.getMessageCountSince(afterMessageId);

            if (Checkpoints.shouldCheckpoint(messagesSinceCheckpoint, config.checkpointThreshold())) {
                createCheckpoint();
            }
        }
    }

    /**
     * Create a checkpoint by summarizing recent messages.
     */
    private void createCheckpoint() {
        try {
            Checkpoint latest = session.getLatestCheckpoint();
            List<Message> toSummarize = latest != null
                ? session.loadMessagesAfterCheckpoint()
                : session.loadMessages();

            if (toSummarize.isEmpty()) {
                log.debug("No messages to summarize for checkpoint");
                return;
            }

            String summarizationPrompt = Checkpoints.buildSummarizationPrompt(toSummarize);

            // Direct LLM call for summarization - no streaming needed
            ChatResponse response = llm.chat(ChatRequest.builder()
                .model(config.llm().model())
                .maxTokens(1000)
                .systemPrompt("You are a summarizer. Be concise and focus on key information.")
                .messages(List.of(Message.user(summarizationPrompt)))
                .stream(false)
                .build());

            String summary = response.getText();
            long lastMessageId = session.getLastMessageId();
            session.createCheckpoint(summary, lastMessageId);

            log.info("Created checkpoint after message {} ({} messages summarized)",
                lastMessageId, toSummarize.size());
        } catch (Exception e) {
            log.warn("Checkpoint creation failed, continuing: {}", e.getMessage());
        }
    }

    private StreamHandler createStreamHandler() {
        return new StreamHandler() {
            @Override
            public void onStart(String messageId) {
                log.debug("Stream started: {}", messageId);
            }

            @Override
            public void onTextDelta(String text) {
                System.out.print(text);
                System.out.flush();
            }

            @Override
            public void onThinkingDelta(String thinking) {
                // Show thinking in dim text
                System.out.print("\u001B[2m" + thinking + "\u001B[0m");
                System.out.flush();
            }

            @Override
            public void onToolUseStart(String toolId, String toolName) {
                System.out.print("\n\u001B[35m[" + toolName + "]\u001B[0m ");
                System.out.flush();
            }

            @Override
            public void onToolInputDelta(String toolId, String jsonDelta) {
                // Don't print raw JSON
            }

            @Override
            public void onToolUseEnd(String toolId, String toolName, Map<String, Object> input) {
                System.out.println("\u001B[2m" + formatToolInput(input) + "\u001B[0m");
            }

            @Override
            public void onComplete(ChatResponse response) {
                log.debug("Stream complete. Stop reason: {}", response.stopReason());
            }

            @Override
            public void onError(Exception error) {
                System.out.println("\n\u001B[31mError: " + error.getMessage() + "\u001B[0m");
            }

            private String formatToolInput(Map<String, Object> input) {
                if (input == null || input.isEmpty()) {
                    return "()";
                }
                StringBuilder sb = new StringBuilder("(");
                boolean first = true;
                for (var entry : input.entrySet()) {
                    if (!first) sb.append(", ");
                    first = false;
                    sb.append(entry.getKey()).append("=");
                    Object v = entry.getValue();
                    if (v instanceof String s) {
                        if (s.length() > 50) {
                            sb.append("\"").append(s.substring(0, 47)).append("...\"");
                        } else {
                            sb.append("\"").append(s).append("\"");
                        }
                    } else {
                        sb.append(v);
                    }
                }
                sb.append(")");
                return sb.toString();
            }
        };
    }

    @Override
    public void close() {
        llm.close();
    }
}
