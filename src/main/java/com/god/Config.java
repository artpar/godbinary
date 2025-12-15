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
    SafetyConfig safety
) {
    public record LLMConfig(
        String provider,
        String api_key,
        String model
    ) {
        public String resolvedApiKey() {
            if (api_key.startsWith("${") && api_key.endsWith("}")) {
                String envVar = api_key.substring(2, api_key.length() - 1);
                return System.getenv(envVar);
            }
            return api_key;
        }
    }

    public record RuntimeConfig(
        long idle_interval_ms,
        int max_outcomes,
        boolean interactive
    ) {}

    public record SafetyConfig(
        long sandbox_timeout_ms,
        List<String> protected_classes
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
            new LLMConfig("anthropic", System.getenv("ANTHROPIC_API_KEY"), "claude-sonnet-4-20250514"),
            new RuntimeConfig(5000, 100, true),  // interactive=true by default
            new SafetyConfig(10000, List.of("com.god.Runtime", "com.god.Memory", "com.god.Store"))
        );
    }
}
