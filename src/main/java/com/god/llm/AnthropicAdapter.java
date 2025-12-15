package com.god.llm;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.god.llm.message.*;
import com.god.llm.tool.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * LLM Adapter implementation using raw HTTP client.
 * Supports Claude Haiku 4.5 with streaming, tools, and extended thinking.
 */
public class AnthropicAdapter implements LLMAdapter {
    private static final Logger log = LoggerFactory.getLogger(AnthropicAdapter.class);
    private static final String API_URL = "https://api.anthropic.com/v1/messages";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String defaultModel;
    private final int maxToolIterations;

    public AnthropicAdapter(String apiKey) {
        this(apiKey, "claude-haiku-4-5-20241022", 50);
    }

    public AnthropicAdapter(String apiKey, String defaultModel) {
        this(apiKey, defaultModel, 50);
    }

    public AnthropicAdapter(String apiKey, String defaultModel, int maxToolIterations) {
        this.apiKey = apiKey;
        this.defaultModel = defaultModel;
        this.maxToolIterations = maxToolIterations;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .build();
        this.objectMapper = new ObjectMapper();
        log.info("AnthropicAdapter initialized with model: {}, tool limit: {}", defaultModel, maxToolIterations);
    }

    @Override
    public ChatResponse chat(ChatRequest request) throws LLMException {
        return chatStream(request, StreamHandler.NOOP);
    }

    @Override
    public ChatResponse chatStream(ChatRequest request, StreamHandler handler) throws LLMException {
        try {
            String requestBody = buildRequestBody(request);
            log.debug("Request body length: {}", requestBody.length());

            if (request.stream()) {
                return executeStreaming(requestBody, handler);
            } else {
                return executeSync(requestBody, handler);
            }
        } catch (Exception e) {
            handler.onError(e);
            throw wrapException(e);
        }
    }

    @Override
    public ChatResponse chatWithTools(ChatRequest request, ToolRegistry tools) throws LLMException {
        return chatStreamWithTools(request, tools, StreamHandler.NOOP);
    }

    @Override
    public ChatResponse chatStreamWithTools(ChatRequest request, ToolRegistry tools, StreamHandler handler) throws LLMException {
        ToolExecutionLoop loop = new ToolExecutionLoop(tools, maxToolIterations);
        return loop.execute(request, this::chatStream, handler);
    }

    @Override
    public void close() {
        // HttpClient doesn't need explicit closing
    }

    private String buildRequestBody(ChatRequest request) throws JsonProcessingException {
        ObjectNode root = objectMapper.createObjectNode();

        root.put("model", request.model() != null ? request.model() : defaultModel);
        root.put("max_tokens", request.maxTokens());

        if (request.systemPrompt() != null && !request.systemPrompt().isEmpty()) {
            root.put("system", request.systemPrompt());
        }

        if (request.temperature() != null) {
            root.put("temperature", request.temperature());
        }

        if (request.stream()) {
            root.put("stream", true);
        }

        // Messages
        ArrayNode messagesNode = root.putArray("messages");
        for (Message msg : request.messages()) {
            ObjectNode msgNode = messagesNode.addObject();
            msgNode.put("role", msg.role() == Role.USER ? "user" : "assistant");

            ArrayNode contentNode = msgNode.putArray("content");
            for (ContentBlock block : msg.content()) {
                addContentBlock(contentNode, block);
            }
        }

        // Tools
        if (request.tools() != null && !request.tools().isEmpty()) {
            ArrayNode toolsNode = root.putArray("tools");
            for (ToolDefinition tool : request.tools()) {
                ObjectNode toolNode = toolsNode.addObject();
                toolNode.put("name", tool.name());
                toolNode.put("description", tool.description());

                ObjectNode schemaNode = toolNode.putObject("input_schema");
                schemaNode.put("type", "object");

                ObjectNode propsNode = schemaNode.putObject("properties");
                for (var entry : tool.inputSchema().properties().entrySet()) {
                    ObjectNode propNode = propsNode.putObject(entry.getKey());
                    propNode.put("type", entry.getValue().type());
                    propNode.put("description", entry.getValue().description());
                    if (entry.getValue().enumValues() != null && !entry.getValue().enumValues().isEmpty()) {
                        ArrayNode enumNode = propNode.putArray("enum");
                        for (String v : entry.getValue().enumValues()) {
                            enumNode.add(v);
                        }
                    }
                }

                if (!tool.inputSchema().required().isEmpty()) {
                    ArrayNode reqNode = schemaNode.putArray("required");
                    for (String r : tool.inputSchema().required()) {
                        reqNode.add(r);
                    }
                }
            }
        }

        // Extended thinking
        if (request.thinking() != null && request.thinking().enabled()) {
            ObjectNode thinkingNode = root.putObject("thinking");
            thinkingNode.put("type", "enabled");
            thinkingNode.put("budget_tokens", request.thinking().budgetTokens());
        }

        return objectMapper.writeValueAsString(root);
    }

    private void addContentBlock(ArrayNode contentNode, ContentBlock block) {
        ObjectNode blockNode = contentNode.addObject();

        switch (block) {
            case ContentBlock.Text t -> {
                blockNode.put("type", "text");
                blockNode.put("text", t.text());
            }
            case ContentBlock.ToolUse tu -> {
                blockNode.put("type", "tool_use");
                blockNode.put("id", tu.id());
                blockNode.put("name", tu.name());
                blockNode.set("input", objectMapper.valueToTree(tu.input()));
            }
            case ContentBlock.ToolResult tr -> {
                blockNode.put("type", "tool_result");
                blockNode.put("tool_use_id", tr.toolUseId());
                blockNode.put("content", tr.content());
                if (tr.isError()) {
                    blockNode.put("is_error", true);
                }
            }
            case ContentBlock.Thinking th -> {
                blockNode.put("type", "thinking");
                blockNode.put("thinking", th.thinking());
            }
        }
    }

    private ChatResponse executeSync(String requestBody, StreamHandler handler) throws Exception {
        HttpRequest httpRequest = HttpRequest.newBuilder()
            .uri(URI.create(API_URL))
            .header("Content-Type", "application/json")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .POST(HttpRequest.BodyPublishers.ofString(requestBody))
            .timeout(Duration.ofMinutes(5))
            .build();

        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new LLMException(response.statusCode(), "api_error",
                "API error: " + response.statusCode() + " - " + response.body());
        }

        JsonNode root = objectMapper.readTree(response.body());
        return parseResponse(root, handler);
    }

    private ChatResponse executeStreaming(String requestBody, StreamHandler handler) throws Exception {
        HttpRequest httpRequest = HttpRequest.newBuilder()
            .uri(URI.create(API_URL))
            .header("Content-Type", "application/json")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .POST(HttpRequest.BodyPublishers.ofString(requestBody))
            .timeout(Duration.ofMinutes(5))
            .build();

        HttpResponse<java.io.InputStream> response = httpClient.send(httpRequest,
            HttpResponse.BodyHandlers.ofInputStream());

        if (response.statusCode() != 200) {
            String body = new String(response.body().readAllBytes());
            throw new LLMException(response.statusCode(), "api_error",
                "API error: " + response.statusCode() + " - " + body);
        }

        return parseStreamingResponse(response.body(), handler);
    }

    private ChatResponse parseResponse(JsonNode root, StreamHandler handler) {
        String id = root.path("id").asText();
        handler.onStart(id);

        ChatResponse.Builder builder = ChatResponse.builder()
            .id(id)
            .model(root.path("model").asText());

        // Parse stop reason
        String stopReason = root.path("stop_reason").asText();
        builder.stopReason(parseStopReason(stopReason));

        // Parse usage
        JsonNode usageNode = root.path("usage");
        builder.usage(new Usage(
            usageNode.path("input_tokens").asInt(),
            usageNode.path("output_tokens").asInt(),
            0
        ));

        // Parse content
        JsonNode contentNode = root.path("content");
        for (JsonNode block : contentNode) {
            ContentBlock parsed = parseContentBlock(block);
            builder.addContent(parsed);

            // Notify handler
            if (parsed instanceof ContentBlock.Text t) {
                handler.onTextDelta(t.text());
            } else if (parsed instanceof ContentBlock.ToolUse tu) {
                handler.onToolUseStart(tu.id(), tu.name());
                handler.onToolUseEnd(tu.id(), tu.name(), tu.input());
            } else if (parsed instanceof ContentBlock.Thinking th) {
                handler.onThinkingDelta(th.thinking());
            }
        }

        ChatResponse result = builder.build();
        handler.onComplete(result);
        return result;
    }

    private ChatResponse parseStreamingResponse(java.io.InputStream inputStream, StreamHandler handler)
            throws IOException {
        ChatResponse.Builder builder = ChatResponse.builder();

        // Track content blocks by index to maintain order
        Map<Integer, String> blockTypes = new HashMap<>();
        Map<Integer, StringBuilder> textBuilders = new HashMap<>();
        Map<Integer, StringBuilder> thinkingBuilders = new HashMap<>();
        Map<Integer, StringBuilder> toolInputBuilders = new HashMap<>();
        Map<Integer, String> toolIds = new HashMap<>();
        Map<Integer, String> toolNames = new HashMap<>();
        int maxIndex = -1;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) continue;

                if (line.startsWith("event: ")) {
                    // Event type line, next line should be data
                    continue;
                }

                if (line.startsWith("data: ")) {
                    String data = line.substring(6);
                    if ("[DONE]".equals(data)) break;

                    try {
                        JsonNode event = objectMapper.readTree(data);
                        String eventType = event.path("type").asText();

                        switch (eventType) {
                            case "message_start" -> {
                                JsonNode message = event.path("message");
                                builder.id(message.path("id").asText());
                                builder.model(message.path("model").asText());
                                handler.onStart(message.path("id").asText());
                            }
                            case "content_block_start" -> {
                                int index = event.path("index").asInt();
                                maxIndex = Math.max(maxIndex, index);
                                JsonNode block = event.path("content_block");
                                String type = block.path("type").asText();
                                blockTypes.put(index, type);

                                if ("text".equals(type)) {
                                    textBuilders.put(index, new StringBuilder());
                                } else if ("thinking".equals(type)) {
                                    thinkingBuilders.put(index, new StringBuilder());
                                } else if ("tool_use".equals(type)) {
                                    String toolId = block.path("id").asText();
                                    String toolName = block.path("name").asText();
                                    toolIds.put(index, toolId);
                                    toolNames.put(index, toolName);
                                    toolInputBuilders.put(index, new StringBuilder());
                                    handler.onToolUseStart(toolId, toolName);
                                }
                            }
                            case "content_block_delta" -> {
                                int index = event.path("index").asInt();
                                JsonNode delta = event.path("delta");
                                String deltaType = delta.path("type").asText();

                                switch (deltaType) {
                                    case "text_delta" -> {
                                        String text = delta.path("text").asText();
                                        StringBuilder tb = textBuilders.get(index);
                                        if (tb != null) {
                                            tb.append(text);
                                        }
                                        handler.onTextDelta(text);
                                    }
                                    case "thinking_delta" -> {
                                        String thinking = delta.path("thinking").asText();
                                        StringBuilder tb = thinkingBuilders.get(index);
                                        if (tb != null) {
                                            tb.append(thinking);
                                        }
                                        handler.onThinkingDelta(thinking);
                                    }
                                    case "input_json_delta" -> {
                                        String jsonDelta = delta.path("partial_json").asText();
                                        StringBuilder tb = toolInputBuilders.get(index);
                                        if (tb != null) {
                                            tb.append(jsonDelta);
                                            handler.onToolInputDelta(toolIds.get(index), jsonDelta);
                                        }
                                    }
                                }
                            }
                            case "content_block_stop" -> {
                                int index = event.path("index").asInt();
                                if (toolIds.containsKey(index)) {
                                    String toolId = toolIds.get(index);
                                    String toolName = toolNames.get(index);
                                    handler.onToolUseEnd(toolId, toolName, null);
                                }
                            }
                            case "message_delta" -> {
                                JsonNode delta = event.path("delta");
                                String stopReason = delta.path("stop_reason").asText();
                                if (!stopReason.isEmpty()) {
                                    builder.stopReason(parseStopReason(stopReason));
                                }

                                JsonNode usage = event.path("usage");
                                builder.usage(new Usage(
                                    0, // Input tokens not in delta
                                    usage.path("output_tokens").asInt(),
                                    0
                                ));
                            }
                            case "message_stop" -> {
                                // Stream complete
                            }
                            case "error" -> {
                                String errorMsg = event.path("error").path("message").asText();
                                throw new LLMException("Stream error: " + errorMsg);
                            }
                        }
                    } catch (JsonProcessingException e) {
                        log.warn("Failed to parse streaming event: {}", data, e);
                    }
                }
            }
        }

        // Add content blocks in order by index
        for (int i = 0; i <= maxIndex; i++) {
            String type = blockTypes.get(i);
            if (type == null) continue;

            switch (type) {
                case "text" -> {
                    StringBuilder tb = textBuilders.get(i);
                    if (tb != null && !tb.isEmpty()) {
                        builder.addText(tb.toString());
                    }
                }
                case "thinking" -> {
                    StringBuilder tb = thinkingBuilders.get(i);
                    if (tb != null && !tb.isEmpty()) {
                        builder.addThinking(tb.toString());
                    }
                }
                case "tool_use" -> {
                    String toolId = toolIds.get(i);
                    String toolName = toolNames.get(i);
                    StringBuilder inputBuilder = toolInputBuilders.get(i);
                    String jsonInput = inputBuilder != null ? inputBuilder.toString() : "";
                    Map<String, Object> input = parseToolInput(jsonInput);
                    builder.addToolUse(toolId, toolName, input);
                }
            }
        }

        ChatResponse result = builder.build();
        handler.onComplete(result);
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseToolInput(String json) {
        if (json == null || json.isEmpty()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            log.warn("Failed to parse tool input JSON: {}", json, e);
            return Map.of();
        }
    }

    private ContentBlock parseContentBlock(JsonNode block) {
        String type = block.path("type").asText();

        return switch (type) {
            case "text" -> new ContentBlock.Text(block.path("text").asText());
            case "tool_use" -> {
                @SuppressWarnings("unchecked")
                Map<String, Object> input = objectMapper.convertValue(block.path("input"), Map.class);
                yield new ContentBlock.ToolUse(
                    block.path("id").asText(),
                    block.path("name").asText(),
                    input != null ? input : Map.of()
                );
            }
            case "thinking" -> new ContentBlock.Thinking(block.path("thinking").asText());
            default -> new ContentBlock.Text("");
        };
    }

    private StopReason parseStopReason(String reason) {
        if (reason == null || reason.isEmpty()) return StopReason.END_TURN;
        return switch (reason) {
            case "end_turn" -> StopReason.END_TURN;
            case "tool_use" -> StopReason.TOOL_USE;
            case "max_tokens" -> StopReason.MAX_TOKENS;
            case "stop_sequence" -> StopReason.STOP_SEQUENCE;
            default -> StopReason.END_TURN;
        };
    }

    private LLMException wrapException(Exception e) {
        if (e instanceof LLMException le) {
            return le;
        }
        return new LLMException("LLM request failed: " + e.getMessage(), e);
    }
}
