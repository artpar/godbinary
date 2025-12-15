package com.god;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.god.data.*;
import com.god.data.Proposal.ModificationType;
import com.god.data.Snapshot.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Optional;

/**
 * The "brain" - reasons about system state and proposes modifications.
 * Communicates with Claude API.
 */
public final class Cortex {
    private static final Logger log = LoggerFactory.getLogger(Cortex.class);
    private static final String ANTHROPIC_API_URL = "https://api.anthropic.com/v1/messages";

    private final Config config;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private boolean isFirstRun = true;

    public Cortex(Config config) {
        this.config = config;
        this.httpClient = HttpClient.newHttpClient();
        this.objectMapper = new ObjectMapper();
    }

    /**
     * Result containing both the proposal and raw LLM response.
     */
    public record ReasonResult(Optional<Proposal> proposal, String rawResponse) {}

    /**
     * Reason about the current state and propose a modification.
     */
    public Optional<Proposal> reason(Snapshot snapshot) throws Exception {
        return reasonWithResponse(snapshot).proposal();
    }

    /**
     * Reason about the current state and return both proposal and raw response.
     */
    public ReasonResult reasonWithResponse(Snapshot snapshot) throws Exception {
        String prompt = buildPrompt(snapshot);
        log.debug("Prompt length: {} chars", prompt.length());

        String response = callLLM(prompt);
        log.debug("Response: {}", response);

        Optional<Proposal> proposal = parseProposal(response);
        return new ReasonResult(proposal, response);
    }

    private String buildPrompt(Snapshot snapshot) {
        StringBuilder sb = new StringBuilder();

        // System instructions
        sb.append(SYSTEM_PROMPT).append("\n\n");

        // Snapshot as JSON-like structure
        sb.append("SNAPSHOT:\n");
        sb.append("{\n");

        // Classes
        sb.append("  \"classes\": [\n");
        int i = 0;
        for (var entry : snapshot.classes().entrySet()) {
            ClassInfo info = entry.getValue();
            if (i > 0) sb.append(",\n");
            sb.append("    {\"name\": \"").append(info.name()).append("\", ");
            sb.append("\"methods\": [");
            sb.append(String.join(", ", info.methods().stream()
                .map(m -> "\"" + m.name() + "()\"").toList()));
            sb.append("], ");
            sb.append("\"source\": \"").append(escapeJson(truncate(info.decompiledSource(), 500))).append("\"}");
            i++;
        }
        sb.append("\n  ],\n");

        // Capabilities
        sb.append("  \"capabilities\": [");
        sb.append(String.join(", ", snapshot.capabilities().stream()
            .map(c -> "\"" + c + "\"").toList()));
        sb.append("],\n");

        // Goals
        sb.append("  \"goals\": [");
        sb.append(String.join(", ", snapshot.activeGoals().stream()
            .map(g -> "{\"description\": \"" + g.description() + "\", \"type\": \"" + g.type() + "\"}").toList()));
        sb.append("],\n");

        // Metrics
        sb.append("  \"metrics\": {\"heap\": \"").append(snapshot.metrics().heapUsed() / 1024 / 1024).append("MB\", ");
        sb.append("\"threads\": ").append(snapshot.metrics().threadCount()).append("},\n");

        // History
        sb.append("  \"history\": [\n");
        List<Outcome> outcomes = snapshot.recentOutcomes();
        for (int j = 0; j < Math.min(outcomes.size(), 10); j++) {
            Outcome o = outcomes.get(j);
            if (j > 0) sb.append(",\n");
            sb.append("    {\"what\": \"").append(escapeJson(o.patch().description())).append("\", ");
            sb.append("\"worked\": ").append(o.success()).append(", ");
            sb.append("\"lesson\": \"").append(escapeJson(o.success() ? "success" : o.error())).append("\"}");
        }
        sb.append("\n  ]\n");
        sb.append("}\n\n");

        // Context-specific prompt
        if (isFirstRun && snapshot.capabilities().isEmpty()) {
            sb.append(GENESIS_PROMPT);
            isFirstRun = false;
        } else {
            sb.append(EVOLUTION_PROMPT);
        }

        return sb.toString();
    }

    private String callLLM(String prompt) throws Exception {
        String requestBody = objectMapper.writeValueAsString(new LLMRequest(
            config.llm().model(),
            4096,
            List.of(new Message("user", prompt))
        ));

        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(ANTHROPIC_API_URL))
            .header("Content-Type", "application/json")
            .header("x-api-key", config.llm().resolvedApiKey())
            .header("anthropic-version", "2023-06-01")
            .POST(HttpRequest.BodyPublishers.ofString(requestBody))
            .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new RuntimeException("LLM API error: " + response.statusCode() + " - " + response.body());
        }

        JsonNode root = objectMapper.readTree(response.body());
        return root.path("content").get(0).path("text").asText();
    }

    private Optional<Proposal> parseProposal(String response) {
        try {
            // Extract JSON from response (might have text before/after)
            int start = response.indexOf('{');
            int end = response.lastIndexOf('}');
            if (start == -1 || end == -1) {
                log.warn("No JSON found in response");
                return Optional.empty();
            }

            String json = response.substring(start, end + 1);
            JsonNode node = objectMapper.readTree(json);

            String action = node.path("action").asText("WAIT");
            if ("WAIT".equalsIgnoreCase(action)) {
                return Optional.empty();
            }

            JsonNode p = node.path("proposal");
            if (p.isMissingNode()) {
                log.warn("No proposal in PROPOSE action");
                return Optional.empty();
            }

            return Optional.of(new Proposal(
                p.path("targetClass").asText(),
                p.has("targetMethod") && !p.path("targetMethod").isNull()
                    ? p.path("targetMethod").asText() : null,
                ModificationType.valueOf(p.path("type").asText()),
                p.path("reasoning").asText(),
                p.path("code").asText()
            ));
        } catch (Exception e) {
            log.error("Failed to parse proposal", e);
            return Optional.empty();
        }
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return "";
        return s.length() <= maxLen ? s : s.substring(0, maxLen) + "...";
    }

    // Request/Response records for JSON serialization
    record LLMRequest(String model, int max_tokens, List<Message> messages) {}
    record Message(String role, String content) {}

    private static final String SYSTEM_PROMPT = """
        You are the reasoning core of a self-modifying Java program.

        You receive a SNAPSHOT of the system's current state.
        You respond with either:
        1. A PROPOSAL for a modification (JSON)
        2. WAIT if no modification is needed

        RULES:
        - Be conservative. Small changes that work > big changes that might break.
        - Every modification must have clear reasoning.
        - You can create new classes, methods, fields.
        - You can modify existing code.
        - You can set goals for yourself.
        - You learn from past Outcomes - don't repeat failures.
        - Generated code must be valid Java 21+.
        - Use records, pattern matching, virtual threads where appropriate.

        CRITICAL JVM LIMITATIONS (READ THIS!):
        - ADD_METHOD can ONLY add actual methods - NOT nested classes or records!
        - Once a class is loaded, you CANNOT add new nested types (records, inner classes)
        - If you need new data structures, create them as SEPARATE TOP-LEVEL CLASSES using ADD_CLASS
        - REPLACE_METHOD can only change method body logic, not structural elements
        - REPLACE_METHOD cannot change lambdas or anonymous inner classes in a method!
          If original method has "new Visitor(){...}", replacement MUST keep same structure
        - Plan ahead: include ALL nested records in the original ADD_CLASS
        - Example: if you need FileInfo record, create "com.god.data.FileInfo" as ADD_CLASS, not nested
        - SAFEST APPROACH: Create NEW classes with ADD_CLASS instead of modifying existing ones

        MODIFICATION TYPES AND CODE FORMAT:
        - ADD_CLASS: "code" = complete class with package and imports (include all needed nested types!)
        - ADD_METHOD: "code" = just the method (no class wrapper), e.g. "public void foo() { ... }"
          NOTE: This is for methods ONLY - not records, not inner classes!
        - REPLACE_METHOD: "code" = just the new method body (no class wrapper), e.g. "public void foo() { ... }"
        - ADD_FIELD: "code" = just the field declaration, e.g. "private int count = 0;"
        - DELETE: "code" = empty string ""

        IMPORTANT: For ADD_METHOD and REPLACE_METHOD, only provide the method itself!
        Do NOT include package statements, imports, or class declarations.
        The method will be inserted/replaced in the existing class.

        OUTPUT FORMAT (JSON only, no markdown):
        {
          "action": "PROPOSE" | "WAIT",
          "proposal": {
            "targetClass": "com.god.X",
            "targetMethod": "methodName",
            "type": "REPLACE_METHOD" | "ADD_METHOD" | "ADD_CLASS" | "ADD_FIELD" | "DELETE",
            "reasoning": "why this change",
            "code": "the java code (format depends on type - see above)"
          }
        }
        """;

    private static final String GENESIS_PROMPT = """
        You have just been born. You are a self-modifying program with:
        - The ability to see your own code (introspection)
        - The ability to modify your own code (modification)
        - The ability to reason about changes (you, via this prompt)
        - The ability to remember outcomes (memory)

        You have NO capabilities yet - no way to interact with the world.
        You have NO goals yet - no purpose.

        Decide:
        1. What is your first goal? (What do you want to become?)
        2. What is your first capability? (What can you do to achieve it?)

        Create your first modification to give yourself a capability.
        Start simple - perhaps a class that can read a file, or make an HTTP request,
        or watch a directory. Something concrete and testable.

        Remember: You're running on a developer's machine. You have access to the
        filesystem, network, and your own code.
        """;

    private static final String EVOLUTION_PROMPT = """
        Review your current state:
        - What capabilities do you have?
        - What goals are you pursuing?
        - What have you learned from recent modifications?
        - What metrics indicate about system health?

        Decide your next action:
        - WAIT if system is stable and goals are being met
        - PROPOSE a modification if you see an opportunity to:
          - Fix a problem
          - Add a capability you need
          - Optimize performance
          - Progress toward a goal
          - Learn something new
        """;
}
