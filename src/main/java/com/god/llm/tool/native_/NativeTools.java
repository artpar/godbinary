package com.god.llm.tool.native_;

import com.god.core.Compiler;
import com.god.core.Deployer;
import com.god.llm.tool.ToolRegistry;
import com.god.session.SessionStore;

import java.nio.file.Path;
import java.util.Set;

/**
 * Convenience class for registering all native Claude-compatible tools.
 */
public class NativeTools {

    private BashTool bashTool;
    private TextEditorTool textEditorTool;
    private MemoryTool memoryTool;
    private CodeExecutionTool codeExecutionTool;
    private WebFetchTool webFetchTool;
    private ToolSearchTool toolSearchTool;

    /**
     * Create native tools with all dependencies.
     *
     * @param compiler       the compiler for code execution
     * @param deployer       the deployer for code execution
     * @param sessionStore   the session store for memory persistence
     * @param workingDir     the working directory for bash and text editor
     * @param registry       the tool registry (for tool search)
     */
    public NativeTools(
            Compiler compiler,
            Deployer deployer,
            SessionStore sessionStore,
            Path workingDir,
            ToolRegistry registry) {

        this.bashTool = new BashTool(workingDir);
        this.textEditorTool = new TextEditorTool(workingDir);
        this.memoryTool = new MemoryTool(sessionStore);
        this.codeExecutionTool = new CodeExecutionTool(compiler, deployer);
        this.webFetchTool = new WebFetchTool();
        this.toolSearchTool = new ToolSearchTool(registry);
    }

    // Private constructor for builder
    private NativeTools() {}

    /**
     * Create a builder for NativeTools.
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Register all available tools with the given registry.
     */
    public void registerAll(ToolRegistry registry) {
        if (bashTool != null) {
            bashTool.registerWith(registry);
        }
        if (textEditorTool != null) {
            textEditorTool.registerWith(registry);
        }
        if (memoryTool != null) {
            memoryTool.registerWith(registry);
        }
        if (codeExecutionTool != null) {
            codeExecutionTool.registerWith(registry);
        }
        if (webFetchTool != null) {
            webFetchTool.registerWith(registry);
        }
        if (toolSearchTool != null) {
            toolSearchTool.registerWith(registry);
        }
    }

    /**
     * Register only the bash tool.
     */
    public void registerBash(ToolRegistry registry) {
        if (bashTool != null) {
            bashTool.registerWith(registry);
        }
    }

    /**
     * Register only the text editor tool.
     */
    public void registerTextEditor(ToolRegistry registry) {
        if (textEditorTool != null) {
            textEditorTool.registerWith(registry);
        }
    }

    /**
     * Register only the memory tool.
     */
    public void registerMemory(ToolRegistry registry) {
        if (memoryTool != null) {
            memoryTool.registerWith(registry);
        }
    }

    /**
     * Register only the code execution tool.
     */
    public void registerCodeExecution(ToolRegistry registry) {
        if (codeExecutionTool != null) {
            codeExecutionTool.registerWith(registry);
        }
    }

    /**
     * Register only the web fetch tool.
     */
    public void registerWebFetch(ToolRegistry registry) {
        if (webFetchTool != null) {
            webFetchTool.registerWith(registry);
        }
    }

    /**
     * Register only the tool search tool.
     */
    public void registerToolSearch(ToolRegistry registry) {
        if (toolSearchTool != null) {
            toolSearchTool.registerWith(registry);
        }
    }

    // Getters for individual tools

    public BashTool getBashTool() {
        return bashTool;
    }

    public TextEditorTool getTextEditorTool() {
        return textEditorTool;
    }

    public MemoryTool getMemoryTool() {
        return memoryTool;
    }

    public CodeExecutionTool getCodeExecutionTool() {
        return codeExecutionTool;
    }

    public WebFetchTool getWebFetchTool() {
        return webFetchTool;
    }

    public ToolSearchTool getToolSearchTool() {
        return toolSearchTool;
    }

    /**
     * Builder for creating NativeTools with optional components.
     */
    public static class Builder {
        private Compiler compiler;
        private Deployer deployer;
        private SessionStore sessionStore;
        private Path workingDir = Path.of(System.getProperty("user.dir"));
        private ToolRegistry registry;
        private int maxWebContentLength = 100_000;
        private Set<String> allowedDomains = Set.of();
        private Set<String> blockedDomains = Set.of();
        private int bashTimeoutSeconds = 120;

        public Builder compiler(Compiler compiler) {
            this.compiler = compiler;
            return this;
        }

        public Builder deployer(Deployer deployer) {
            this.deployer = deployer;
            return this;
        }

        public Builder sessionStore(SessionStore sessionStore) {
            this.sessionStore = sessionStore;
            return this;
        }

        public Builder workingDir(Path workingDir) {
            this.workingDir = workingDir;
            return this;
        }

        public Builder registry(ToolRegistry registry) {
            this.registry = registry;
            return this;
        }

        public Builder webMaxContentLength(int maxLength) {
            this.maxWebContentLength = maxLength;
            return this;
        }

        public Builder webAllowedDomains(Set<String> domains) {
            this.allowedDomains = domains;
            return this;
        }

        public Builder webBlockedDomains(Set<String> domains) {
            this.blockedDomains = domains;
            return this;
        }

        public Builder bashTimeoutSeconds(int seconds) {
            this.bashTimeoutSeconds = seconds;
            return this;
        }

        public NativeTools build() {
            NativeTools tools = new NativeTools();

            tools.bashTool = new BashTool(workingDir, bashTimeoutSeconds);
            tools.textEditorTool = new TextEditorTool(workingDir);
            tools.webFetchTool = new WebFetchTool(maxWebContentLength, allowedDomains, blockedDomains);

            if (sessionStore != null) {
                tools.memoryTool = new MemoryTool(sessionStore);
            }

            if (compiler != null && deployer != null) {
                tools.codeExecutionTool = new CodeExecutionTool(compiler, deployer);
            }

            if (registry != null) {
                tools.toolSearchTool = new ToolSearchTool(registry);
            }

            return tools;
        }
    }
}
