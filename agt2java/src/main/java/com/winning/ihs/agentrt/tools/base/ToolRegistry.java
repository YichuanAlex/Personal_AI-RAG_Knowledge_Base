package com.winning.ihs.agentrt.tools.base;

import org.springframework.ai.tool.ToolCallback;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tool registry — mirrors TS agent/tools/core/ToolRegistry.ts 1:1.
 *
 * TS ToolRegistry aggregates all available tools:
 * 1. Built-in tools (BashTool, ReadTool, GlobTool, GrepTool, EditTool, WriteTool, etc.)
 * 2. Feature-flag-conditional tools (BatchTool, LspTool, PlanEnter/Exit, Memory tools, etc.)
 * 3. MCP tools from connected MCP servers
 * 4. Custom tools from bundle directories
 * 5. InvalidTool as fallback for unmapped tool names
 *
 * TS ToolRegistry.tools(model, agent?) filters the tool list:
 * - apply_patch only for GPT models
 * - edit/write hidden for some providers
 * - codesearch/websearch gated by provider or config flags
 *
 * Java adaptation: aggregates @McpTool/@Tool ToolCallbacks from existing
 * mcp.tools classes + MCP tools from McpClientService.
 */
public class ToolRegistry {

    /** 已注册的工具注册表 — 对应 TS ToolRegistry.state().tools */
    private static final Map<String, ToolCallback> registry = new HashMap<>();

    /**
     * Register a tool callback — mirrors TS ToolRegistry.register(tool).
     *
     * @param toolName Tool name
     * @param callback Spring AI ToolCallback
     */
    public static void register(String toolName, ToolCallback callback) {
        registry.put(toolName, callback);
    }

    /**
     * Get all registered tool IDs — mirrors TS ToolRegistry.ids().
     *
     * @return List of all tool names
     */
    public static List<String> ids() {
        return new ArrayList<>(registry.keySet());
    }

    /**
     * Get all registered tools — mirrors TS ToolRegistry.all().
     *
     * @return List of all ToolCallbacks
     */
    public static List<ToolCallback> all() {
        return new ArrayList<>(registry.values());
    }

    /**
     * Get filtered tools for a model/agent — mirrors TS ToolRegistry.tools(model, agent?).
     *
     * @param modelID    The model ID for provider-specific filtering
     * @param agentName  The agent name for permission-based filtering
     * @return Map of tool name → ToolCallback
     */
    public static Map<String, ToolCallback> tools(String modelID, String agentName) {
        // Currently returns all registered tools without filtering
        // When fully integrated: filter by AgentResourceAllow.actionForTool(agent, toolName)
        return new HashMap<>(registry);
    }

     public static void upsertCustomTool(String toolName, ToolCallback callback, boolean overwrite) {
        if (overwrite || !ToolRegistry.ids().contains(toolName)) {
            ToolRegistry.register(toolName, callback);
        }
    }
}