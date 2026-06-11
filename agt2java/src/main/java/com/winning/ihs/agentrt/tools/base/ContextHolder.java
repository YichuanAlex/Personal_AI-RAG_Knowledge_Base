package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.core.interact.InteractRequest;

/**
 * ThreadLocal holder for current tool call context.
 * Set by PromptService before tool execution, read by interact tools.
 * Mirrors TS ToolContext concept — provides messageID/callID to interact tools
 * without requiring them to depend on PromptService internals.
 */
/** 工具上下文 ThreadLocal 持有器 — 对应 TS ToolContext 概念 */
public class ContextHolder {
    private static final ThreadLocal<InteractRequest.ToolContext> TOOL_CTX = new ThreadLocal<>(); // 工具上下文
    private static final ThreadLocal<String> SESSION_ID = new ThreadLocal<>(); // 会话 ID
    private static final ThreadLocal<String> AGENT_NAME = new ThreadLocal<>(); // Agent 名称
    private static final ThreadLocal<String> MODEL_ID = new ThreadLocal<>(); // 模型 ID

    public static void set(InteractRequest.ToolContext ctx) { TOOL_CTX.set(ctx); }
    public static InteractRequest.ToolContext get() { return TOOL_CTX.get(); }
    public static void setSessionID(String id) { SESSION_ID.set(id); }
    public static String getSessionID() { return SESSION_ID.get(); }
    public static void setAgentName(String name) { AGENT_NAME.set(name); }
    public static String getAgentName() { return AGENT_NAME.get(); }
    public static void setModelID(String id) { MODEL_ID.set(id); }
    public static String getModelID() { return MODEL_ID.get(); }
    public static void clear() { TOOL_CTX.remove(); SESSION_ID.remove(); AGENT_NAME.remove(); MODEL_ID.remove(); }
}