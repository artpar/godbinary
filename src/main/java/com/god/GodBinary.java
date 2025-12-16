package com.god;

import com.god.session.SQLiteSessionStore;
import com.god.session.Session;
import com.god.session.TokenUsage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * GOD BINARY - Self-modifying LLM-powered program.
 *
 * CLI Usage:
 *   godbinary [options] [prompt]
 *
 * Options:
 *   -s, --session <name>  Use named session (default: timestamp-based)
 *   -c, --continue        Continue the most recent session
 *   -l, --list            List all sessions
 *   -h, --help            Show help
 *   --clear               Clear session and start fresh
 *
 * If no prompt is provided, defaults to "continue".
 */
public final class GodBinary {
    private static final Logger log = LoggerFactory.getLogger(GodBinary.class);
    private static final DateTimeFormatter SESSION_NAME_FORMAT =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    public static void main(String[] args) {
        // Parse arguments - default to timestamp-based session name
        String sessionName = "session-" + LocalDateTime.now().format(SESSION_NAME_FORMAT);
        boolean listSessions = false;
        boolean clearSession = false;
        boolean continueLatest = false;
        String prompt = null;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "-s", "--session" -> {
                    if (i + 1 < args.length) {
                        sessionName = args[++i];
                    }
                }
                case "-l", "--list" -> listSessions = true;
                case "-c", "--continue" -> continueLatest = true;
                case "-h", "--help" -> {
                    printHelp();
                    return;
                }
                case "--clear" -> clearSession = true;
                default -> {
                    if (!args[i].startsWith("-")) {
                        prompt = args[i];
                    }
                }
            }
        }

        try {
            // List sessions and exit
            if (listSessions) {
                listAllSessions();
                return;
            }

            // Continue most recent session
            if (continueLatest) {
                List<String> sessions = SQLiteSessionStore.listSessions();
                if (sessions.isEmpty()) {
                    System.out.println("\u001B[31mNo existing sessions to continue\u001B[0m");
                    System.exit(1);
                }
                sessionName = sessions.get(0);  // Most recent first
                System.out.println("\u001B[2mContinuing session: " + sessionName + "\u001B[0m");
            }

            // Default prompt is "continue" if none provided
            if (prompt == null) {
                prompt = "continue";
            }

            // Load config
            Config config = Config.load();
            log.info("Configuration loaded: provider={}, model={}",
                config.llm().provider(), config.llm().model());

            if (config.llm().resolvedApiKey() == null) {
                System.out.println("\u001B[31mError: No API key found. Set ANTHROPIC_API_KEY environment variable.\u001B[0m");
                System.exit(1);
            }

            // Clear session if requested
            if (clearSession) {
                try {
                    SQLiteSessionStore.deleteSession(sessionName);
                    System.out.println("\u001B[2mCleared session: " + sessionName + "\u001B[0m");
                } catch (Exception e) {
                    // Session didn't exist, that's fine
                }
            }

            // Open or create session
            try (SQLiteSessionStore store = SQLiteSessionStore.openOrCreate(sessionName)) {
                Session session = store.getSession();
                int messageCount = store.getMessageCount();
                TokenUsage usage = store.getTotalUsage();

                // Show session info
                System.out.println("\u001B[2m[" + session.name() + "] " +
                    messageCount + " messages, " +
                    usage.totalTokens() + " tokens\u001B[0m");
                System.out.println();

                // Update session with current model
                store.updateSession(null, config.llm().model());

                log.info("Session: {} ({} messages)", session.name(), messageCount);

                // Run single turn
                try (SingleTurnRunner runner = new SingleTurnRunner(store, config)) {
                    runner.run(prompt);
                }
            }

        } catch (Exception e) {
            System.out.println("\u001B[31mError: " + e.getMessage() + "\u001B[0m");
            log.error("Fatal error", e);
            System.exit(1);
        }
    }

    private static void printBanner() {
        System.out.println();
        System.out.println("\u001B[1m\u001B[35m ██████╗  ██████╗ ██████╗     ██████╗ ██╗███╗   ██╗ █████╗ ██████╗ ██╗   ██╗\u001B[0m");
        System.out.println("\u001B[1m\u001B[35m██╔════╝ ██╔═══██╗██╔══██╗    ██╔══██╗██║████╗  ██║██╔══██╗██╔══██╗╚██╗ ██╔╝\u001B[0m");
        System.out.println("\u001B[1m\u001B[35m██║  ███╗██║   ██║██║  ██║    ██████╔╝██║██╔██╗ ██║███████║██████╔╝ ╚████╔╝ \u001B[0m");
        System.out.println("\u001B[1m\u001B[35m██║   ██║██║   ██║██║  ██║    ██╔══██╗██║██║╚██╗██║██╔══██║██╔══██╗  ╚██╔╝  \u001B[0m");
        System.out.println("\u001B[1m\u001B[35m╚██████╔╝╚██████╔╝██████╔╝    ██████╔╝██║██║ ╚████║██║  ██║██║  ██║   ██║   \u001B[0m");
        System.out.println("\u001B[1m\u001B[35m ╚═════╝  ╚═════╝ ╚═════╝     ╚═════╝ ╚═╝╚═╝  ╚═══╝╚═╝  ╚═╝╚═╝  ╚═╝   ╚═╝   \u001B[0m");
        System.out.println();
    }

    private static void printHelp() {
        System.out.println("Usage: godbinary [options] [prompt]");
        System.out.println();
        System.out.println("Options:");
        System.out.println("  -s, --session <name>  Use named session (default: timestamp-based)");
        System.out.println("  -c, --continue        Continue the most recent session");
        System.out.println("  -l, --list            List all sessions");
        System.out.println("  -h, --help            Show this help");
        System.out.println("  --clear               Clear session history before running");
        System.out.println();
        System.out.println("If no prompt is provided, defaults to 'continue'.");
        System.out.println();
        System.out.println("Examples:");
        System.out.println("  godbinary                              # New session with default prompt");
        System.out.println("  godbinary -c                           # Continue most recent session");
        System.out.println("  godbinary \"explore available packages\"");
        System.out.println("  godbinary -s experiment \"start a new experiment\"");
        System.out.println("  godbinary --clear \"start fresh\"");
        System.out.println("  godbinary --list");
        System.out.println();
    }

    private static void listAllSessions() throws Exception {
        List<String> sessions = SQLiteSessionStore.listSessions();

        if (sessions.isEmpty()) {
            System.out.println("No sessions found.");
            return;
        }

        System.out.println("Sessions:");
        for (String name : sessions) {
            try (SQLiteSessionStore store = SQLiteSessionStore.open(name)) {
                Session session = store.getSession();
                int count = store.getMessageCount();
                TokenUsage usage = store.getTotalUsage();
                System.out.printf("  %-20s %4d messages  %6d tokens  %s%n",
                    name, count, usage.totalTokens(), session.updatedAt());
            }
        }
    }
}
