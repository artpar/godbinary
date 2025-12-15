package com.god;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Configuration loaded from god.yaml
 */
public record Config(
    LLMConfig llm,
    RuntimeConfig runtime,
    SafetyConfig safety,
    CheckpointConfig checkpoint
) {
    /**
     * Get the checkpoint threshold (number of messages before creating a checkpoint).
     * Defaults to 20 if not configured.
     */
    public int checkpointThreshold() {
        return checkpoint != null && checkpoint.threshold != null ? checkpoint.threshold : 20;
    }

    /**
     * Check if checkpointing is enabled.
     */
    public boolean checkpointEnabled() {
        return checkpoint == null || checkpoint.enabled == null || checkpoint.enabled;
    }
    public record LLMConfig(
        String provider,
        String api_key,
        String model,
        Integer max_tokens,
        Integer tool_limit,
        Double temperature,
        Boolean streaming,
        ThinkingConfig thinking
    ) {
        public String resolvedApiKey() {
            if (api_key != null && api_key.startsWith("${") && api_key.endsWith("}")) {
                String envVar = api_key.substring(2, api_key.length() - 1);
                return System.getenv(envVar);
            }
            return api_key;
        }

        public int maxTokens() {
            return max_tokens != null ? max_tokens : 8192;
        }

        public boolean isStreaming() {
            return streaming != null ? streaming : true;
        }

        public boolean thinkingEnabled() {
            return thinking != null && thinking.enabled != null && thinking.enabled;
        }

        public int thinkingBudget() {
            return thinking != null && thinking.budget_tokens != null ? thinking.budget_tokens : 4000;
        }

        public int toolLimit() {
            return tool_limit != null ? tool_limit : 50;  // Default: 50 (freedom to explore)
        }
    }

    public record ThinkingConfig(
        Boolean enabled,
        Integer budget_tokens
    ) {}

    public record RuntimeConfig(
        long idle_interval_ms,
        int max_outcomes,
        boolean interactive
    ) {}

    public record SafetyConfig(
        long sandbox_timeout_ms,
        List<String> protected_classes
    ) {}

    public record CheckpointConfig(
        Boolean enabled,
        Integer threshold
    ) {}

    public static Config load() throws IOException {
        ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
        File configFile = new File("config/god.yaml");
        if (!configFile.exists()) {
            return defaults();
        }
        return mapper.readValue(configFile, Config.class);
    }

    public static Config defaults() {
        return new Config(
            new LLMConfig(
                "anthropic",
                System.getenv("ANTHROPIC_API_KEY"),
                "claude-haiku-4-5-20241022",
                8192,
                50,    // tool limit: freedom to explore
                null,
                true,  // streaming enabled by default
                new ThinkingConfig(false, 4000)  // thinking disabled by default
            ),
            new RuntimeConfig(5000, 100, true),  // interactive=true by default
            new SafetyConfig(10000, List.of("com.god.core.ClassRegistry", "com.god.core.Compiler", "com.god.core.Deployer")),
            new CheckpointConfig(true, 20)  // checkpoint every 20 messages by default
        );
    }
}
