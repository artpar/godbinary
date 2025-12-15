package com.god.llm;

import com.god.llm.message.ChatRequest;
import com.god.llm.message.ChatResponse;
import com.god.llm.tool.ToolRegistry;

/**
 * Adapter interface for LLM providers.
 */
public interface LLMAdapter {

    /**
     * Send a chat request and get a response (synchronous).
     */
    ChatResponse chat(ChatRequest request) throws LLMException;

    /**
     * Send a chat request with streaming (async callbacks).
     */
    ChatResponse chatStream(ChatRequest request, StreamHandler handler) throws LLMException;

    /**
     * Send a chat request with tools, automatically handling tool calls.
     * Will loop until the model stops or reaches max iterations.
     */
    ChatResponse chatWithTools(ChatRequest request, ToolRegistry tools) throws LLMException;

    /**
     * Send a chat request with tools and streaming.
     */
    ChatResponse chatStreamWithTools(ChatRequest request, ToolRegistry tools, StreamHandler handler) throws LLMException;

    /**
     * Close any resources held by this adapter.
     */
    default void close() {}
}
