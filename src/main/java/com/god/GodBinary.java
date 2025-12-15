package com.god;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * GOD BINARY - Self-modifying LLM-powered program.
 *
 * A blank slate that bootstraps itself into existence,
 * decides its own purpose, and evolves autonomously.
 */
public final class GodBinary {
    private static final Logger log = LoggerFactory.getLogger(GodBinary.class);

    public static void main(String[] args) {
        System.out.println();
        System.out.println("\u001B[1m\u001B[35m ██████╗  ██████╗ ██████╗     ██████╗ ██╗███╗   ██╗ █████╗ ██████╗ ██╗   ██╗\u001B[0m");
        System.out.println("\u001B[1m\u001B[35m██╔════╝ ██╔═══██╗██╔══██╗    ██╔══██╗██║████╗  ██║██╔══██╗██╔══██╗╚██╗ ██╔╝\u001B[0m");
        System.out.println("\u001B[1m\u001B[35m██║  ███╗██║   ██║██║  ██║    ██████╔╝██║██╔██╗ ██║███████║██████╔╝ ╚████╔╝ \u001B[0m");
        System.out.println("\u001B[1m\u001B[35m██║   ██║██║   ██║██║  ██║    ██╔══██╗██║██║╚██╗██║██╔══██║██╔══██╗  ╚██╔╝  \u001B[0m");
        System.out.println("\u001B[1m\u001B[35m╚██████╔╝╚██████╔╝██████╔╝    ██████╔╝██║██║ ╚████║██║  ██║██║  ██║   ██║   \u001B[0m");
        System.out.println("\u001B[1m\u001B[35m ╚═════╝  ╚═════╝ ╚═════╝     ╚═════╝ ╚═╝╚═╝  ╚═══╝╚═╝  ╚═╝╚═╝  ╚═╝   ╚═╝   \u001B[0m");
        System.out.println();
        System.out.println("\u001B[36m        Self-Modifying LLM-Powered Autonomous Program\u001B[0m");
        System.out.println();

        log.info("=== GOD BINARY AWAKENING ===");

        try {
            Config config = Config.load();
            log.info("Configuration loaded: provider={}, model={}",
                config.llm().provider(), config.llm().model());

            if (config.llm().resolvedApiKey() == null) {
                System.out.println("\u001B[31m❌ No API key found. Set ANTHROPIC_API_KEY environment variable.\u001B[0m");
                log.error("No API key found. Set ANTHROPIC_API_KEY environment variable.");
                System.exit(1);
            }

            // Create observer based on config
            RuntimeObserver observer = new ConsoleObserver(config.runtime().interactive());

            System.out.println("\u001B[32m✓ Configuration loaded\u001B[0m");
            System.out.println("\u001B[2m  Provider: " + config.llm().provider() + "\u001B[0m");
            System.out.println("\u001B[2m  Model: " + config.llm().model() + "\u001B[0m");
            System.out.println("\u001B[2m  Interactive: " + config.runtime().interactive() + "\u001B[0m");
            System.out.println();

            GodRuntime runtime = new GodRuntime(config, observer);

            // Shutdown hook for graceful termination
            java.lang.Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("\n\u001B[33mShutdown signal received. Saving state...\u001B[0m");
                log.info("Shutdown signal received. Saving state...");
                runtime.shutdown();
            }));

            System.out.println("\u001B[1m\u001B[33mEntering autonomous loop...\u001B[0m");
            System.out.println("\u001B[2mPress 'q' then Enter at any prompt to quit.\u001B[0m");
            System.out.println();

            log.info("Entering autonomous loop...");
            runtime.run();

        } catch (Exception e) {
            System.out.println("\u001B[31m❌ Fatal error during startup: " + e.getMessage() + "\u001B[0m");
            log.error("Fatal error during startup", e);
            System.exit(1);
        }
    }
}
