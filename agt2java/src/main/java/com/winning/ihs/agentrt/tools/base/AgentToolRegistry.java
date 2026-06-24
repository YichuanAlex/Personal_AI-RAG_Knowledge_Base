package com.winning.ihs.agentrt.tools.base;

import org.springframework.ai.tool.ToolCallback;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/** AgentRT 工具注册表 — 内置 AgentTool + 运行时自定义 ToolCallback */
public final class AgentToolRegistry {

    private static volatile List<AgentTool> builtinTools = List.of();
    private static final Map<String, ToolCallback> customTools = new ConcurrentHashMap<>();

    private AgentToolRegistry() {
    }

    public static void setBuiltinTools(List<AgentTool> tools) {
        builtinTools = List.copyOf(tools);
    }

    public static List<AgentTool> builtinTools() {
        return builtinTools;
    }

    public static void registerCustom(String toolId, ToolCallback callback) {
        customTools.put(toolId, callback);
    }

    public static void upsertCustomTool(String toolId, ToolCallback callback, boolean overwrite) {
        if (overwrite || !customTools.containsKey(toolId)) {
            registerCustom(toolId, callback);
        }
    }

    public static void clearCustomTools() {
        customTools.clear();
    }

    public static void resetForTests() {
        builtinTools = List.of();
        customTools.clear();
    }

    public static List<ToolCallback> toCallbacks() {
        return toCallbacks(ToolScope.global());
    }

    public static List<ToolCallback> toCallbacks(ToolScope scope) {
        List<ToolCallback> callbacks = new ArrayList<>();
        for (AgentTool tool : builtinTools) {
            if (!tool.isRegistered(scope)) {
                continue;
            }
            callbacks.add(tool.toCallback());
        }
        return callbacks;
    }

    public static List<String> allToolIds() {
        return new ArrayList<>(allToolsMap().keySet());
    }

    public static Map<String, ToolCallback> allToolsMap() {
        Map<String, ToolCallback> merged = new LinkedHashMap<>();
        for (ToolCallback callback : toCallbacks()) {
            merged.put(callback.getToolDefinition().name(), callback);
        }
        customTools.forEach(merged::put);
        return merged;
    }

    public static List<ToolCallback> allCallbacks() {
        return allCallbacks(ToolScope.global());
    }

    public static List<ToolCallback> allCallbacks(ToolScope scope) {
        return new ArrayList<>(allToolsMap(scope).values());
    }

    public static Map<String, ToolCallback> allToolsMap(ToolScope scope) {
        Map<String, ToolCallback> merged = new LinkedHashMap<>();
        for (ToolCallback callback : toCallbacks(scope)) {
            merged.put(callback.getToolDefinition().name(), callback);
        }
        customTools.forEach(merged::put);
        return merged;
    }

    public static Set<String> batchDeniedToolIds() {
        return AgentToolSupport.batchDeniedIds(builtinTools);
    }

    public static Stream<AgentTool> registered(ToolScope scope) {
        return builtinTools.stream().filter(tool -> tool.isRegistered(scope));
    }

    public static List<AgentTool> unmodifiableView() {
        return Collections.unmodifiableList(builtinTools);
    }
}
