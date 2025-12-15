package com.god;

import com.god.data.*;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;
import java.nio.file.*;

/**
 * Console-based observer that prints colorful, readable output.
 * Provides full visibility into LLM reasoning and system operations.
 *
 * Supports file-based control via control file:
 * - Write "continue" or "" to proceed
 * - Write "quit" or "q" to stop
 */
public final class ConsoleObserver implements RuntimeObserver {

    // ANSI color codes
    private static final String RESET = "\u001B[0m";
    private static final String BOLD = "\u001B[1m";
    private static final String RED = "\u001B[31m";
    private static final String GREEN = "\u001B[32m";
    private static final String YELLOW = "\u001B[33m";
    private static final String BLUE = "\u001B[34m";
    private static final String MAGENTA = "\u001B[35m";
    private static final String CYAN = "\u001B[36m";
    private static final String WHITE = "\u001B[37m";
    private static final String DIM = "\u001B[2m";

    private static final Path CONTROL_FILE = Path.of("data/god-control");
    private static final long POLL_INTERVAL_MS = 1000;  // Check every second

    private final boolean interactive;
    private final BufferedReader reader;

    public ConsoleObserver(boolean interactive) {
        this.interactive = interactive;
        this.reader = new BufferedReader(new InputStreamReader(System.in));

        // Create control file directory if needed
        try {
            Files.createDirectories(CONTROL_FILE.getParent());
            // Clear any existing control file
            Files.deleteIfExists(CONTROL_FILE);
        } catch (IOException e) {
            // Ignore
        }
    }

    @Override
    public void onIterationStart(int iteration) {
        System.out.println();
        System.out.println(BOLD + CYAN + "╔══════════════════════════════════════════════════════════════════╗" + RESET);
        System.out.println(BOLD + CYAN + "║" + WHITE + "                    GOD BINARY - Iteration " + iteration + "                      " + CYAN + "║" + RESET);
        System.out.println(BOLD + CYAN + "╚══════════════════════════════════════════════════════════════════╝" + RESET);
        System.out.println();
    }

    @Override
    public void onSnapshotCaptured(Snapshot snapshot, int createdClassCount) {
        System.out.println(YELLOW + "📸 SNAPSHOT CAPTURED" + RESET);
        System.out.println(DIM + "   Classes: " + snapshot.classes().size() +
            " (" + createdClassCount + " created) | " +
            "Capabilities: " + snapshot.capabilities().size() + " | " +
            "Heap: " + (snapshot.metrics().heapUsed() / 1024 / 1024) + "MB" + RESET);

        if (!snapshot.capabilities().isEmpty()) {
            System.out.println(DIM + "   Capabilities: " + String.join(", ", snapshot.capabilities()) + RESET);
        }

        if (!snapshot.recentOutcomes().isEmpty()) {
            int successes = (int) snapshot.recentOutcomes().stream().filter(Outcome::success).count();
            int failures = snapshot.recentOutcomes().size() - successes;
            System.out.println(DIM + "   History: " + successes + " success, " + failures + " failures" + RESET);
        }
        System.out.println();
    }

    @Override
    public void onLLMThinking() {
        System.out.print(MAGENTA + "🧠 LLM THINKING..." + RESET);
        System.out.flush();
    }

    @Override
    public void onLLMResponse(String fullResponse) {
        System.out.println(" " + GREEN + "done" + RESET);
        System.out.println();
        System.out.println(CYAN + "🧠 LLM RESPONSE:" + RESET);
        System.out.println(DIM + "─────────────────────────────────────────────────────────────────" + RESET);

        // Pretty print the response, wrapping long lines
        String[] lines = fullResponse.split("\n");
        for (String line : lines) {
            // Highlight JSON blocks
            if (line.trim().startsWith("{") || line.trim().startsWith("}") ||
                line.trim().startsWith("\"")) {
                System.out.println(YELLOW + "   " + line + RESET);
            } else {
                System.out.println(WHITE + "   " + line + RESET);
            }
        }
        System.out.println(DIM + "─────────────────────────────────────────────────────────────────" + RESET);
        System.out.println();
    }

    @Override
    public void onProposal(Proposal proposal) {
        System.out.println(BLUE + "📝 PROPOSAL: " + BOLD + proposal.type() + RESET);
        System.out.println("   " + DIM + "Target: " + RESET + proposal.targetClass());
        if (proposal.targetMethod() != null) {
            System.out.println("   " + DIM + "Method: " + RESET + proposal.targetMethod());
        }
        System.out.println("   " + DIM + "Reason: " + RESET + proposal.reasoning());
        System.out.println();

        // Show code preview (truncated)
        String code = proposal.code();
        if (code != null && !code.isEmpty()) {
            System.out.println(DIM + "   Code preview:" + RESET);
            String[] codeLines = code.split("\n");
            int maxLines = Math.min(10, codeLines.length);
            for (int i = 0; i < maxLines; i++) {
                System.out.println(DIM + "   │ " + codeLines[i] + RESET);
            }
            if (codeLines.length > maxLines) {
                System.out.println(DIM + "   │ ... (" + (codeLines.length - maxLines) + " more lines)" + RESET);
            }
        }
        System.out.println();
    }

    @Override
    public void onNoProposal() {
        System.out.println(YELLOW + "💤 NO PROPOSAL - LLM chose to WAIT" + RESET);
        System.out.println();
    }

    @Override
    public void onCompiling(Proposal proposal) {
        System.out.print(YELLOW + "⚙️  COMPILING " + proposal.targetClass() + "..." + RESET);
        System.out.flush();
    }

    @Override
    public void onCompileError(String error) {
        System.out.println(" " + RED + "FAILED" + RESET);
        System.out.println();
        System.out.println(RED + "   Compilation Error:" + RESET);
        // Show first few lines of error
        String[] errorLines = error.split("\n");
        int maxLines = Math.min(8, errorLines.length);
        for (int i = 0; i < maxLines; i++) {
            System.out.println(RED + "   " + errorLines[i] + RESET);
        }
        if (errorLines.length > maxLines) {
            System.out.println(RED + "   ... (" + (errorLines.length - maxLines) + " more lines)" + RESET);
        }
        System.out.println();
    }

    @Override
    public void onPatchCreated(Patch patch) {
        System.out.println(" " + GREEN + "✓" + RESET);
        System.out.println(DIM + "   Patch: " + patch.description() + RESET);
        System.out.println();
    }

    @Override
    public void onSandboxTesting(Patch patch) {
        System.out.print(YELLOW + "🧪 SANDBOX TESTING..." + RESET);
        System.out.flush();
    }

    @Override
    public void onSandboxResult(Outcome outcome) {
        if (outcome.success()) {
            System.out.println(" " + GREEN + "✓ PASSED" + RESET);
        } else {
            System.out.println(" " + RED + "✗ FAILED" + RESET);
            System.out.println(RED + "   " + outcome.error() + RESET);
        }
        System.out.println();
    }

    @Override
    public void onLiveDeploying(Patch patch) {
        System.out.print(YELLOW + "🚀 LIVE DEPLOYING..." + RESET);
        System.out.flush();
    }

    @Override
    public void onLiveResult(Outcome outcome) {
        if (outcome.success()) {
            System.out.println(" " + GREEN + "✓ SUCCESS" + RESET + " (" + outcome.durationMs() + "ms)");
        } else {
            System.out.println(" " + RED + "✗ FAILED" + RESET);
            System.out.println(RED + "   " + outcome.error() + RESET);
        }
        System.out.println();
    }

    @Override
    public void onRollback(Patch patch) {
        System.out.println(YELLOW + "↩️  ROLLING BACK: " + patch.targetClass() + RESET);
        System.out.println();
    }

    @Override
    public void onError(String phase, Exception e) {
        System.out.println();
        System.out.println(RED + "❌ ERROR in " + phase + ": " + e.getMessage() + RESET);
        System.out.println();
    }

    @Override
    public void onIterationEnd(int iteration) {
        System.out.println(DIM + "────────────────────────────────────────────────────────────────────" + RESET);
    }

    @Override
    public boolean waitForUser() {
        if (!interactive) {
            return true;
        }

        System.out.println();
        System.out.println(BOLD + "⏸️  WAITING FOR CONTROL" + RESET);
        System.out.println(DIM + "   Write to " + CONTROL_FILE.toAbsolutePath() + ":" + RESET);
        System.out.println(DIM + "   • 'c' or 'continue' to proceed" + RESET);
        System.out.println(DIM + "   • 'q' or 'quit' to stop" + RESET);
        System.out.println();
        System.out.flush();

        // Poll control file until we get a command
        while (true) {
            try {
                if (Files.exists(CONTROL_FILE)) {
                    String command = Files.readString(CONTROL_FILE).trim().toLowerCase();
                    Files.delete(CONTROL_FILE);  // Consume the command

                    if (command.isEmpty() || command.equals("c") || command.equals("continue")) {
                        System.out.println(GREEN + "▶️  Continuing..." + RESET);
                        return true;
                    } else if (command.equals("q") || command.equals("quit")) {
                        System.out.println(YELLOW + "⏹️  User requested shutdown." + RESET);
                        return false;
                    } else {
                        System.out.println(YELLOW + "   Unknown command: " + command + RESET);
                    }
                }

                Thread.sleep(POLL_INTERVAL_MS);
            } catch (IOException | InterruptedException e) {
                // Ignore and keep polling
            }
        }
    }
}
