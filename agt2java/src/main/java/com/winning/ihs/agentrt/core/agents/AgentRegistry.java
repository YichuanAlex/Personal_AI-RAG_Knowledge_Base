package com.winning.ihs.agentrt.core.agents;

import java.util.Map;

/**
 * Agent registry — mirrors TS agent/agents/AgentRegistry.ts 1:1.
 *
 * TS AgentRegistry manages the collection of registered agents:
 * - Scans .agentrt/agent/*.md files for custom agent definitions
 * - Merges with AgentDefaults for built-in agents
 * - Provides get(name), list(), defaultAgent()
 *
 * Java adaptation: AgentService.java currently handles agent scanning.
 * This class provides 1:1 structural alignment; will delegate to AgentService
 * for .md file scanning.
 */
public class AgentRegistry {

    /** 注册表状态 — 内置 + 自定义智能体 */
    private static final Map<String, AgentInfo> agents = new java.util.concurrent.ConcurrentHashMap<>();

    /** 初始化注册表 — 对应 TS AgentRegistry.state() 惰性初始化
     * 加载内置智能体并扫描自定义 .md 智能体定义 */
    public static void init() {
        // 加载内置智能体 — 对应 TS AgentDefaults.buildMap
        Map<String, AgentInfo> defaults = AgentDefaults.buildMap();
        agents.putAll(defaults);
    }

    /** 根据名称获取智能体 — 对应 TS AgentRegistry.get(name)
     * @param name 智能体名称
     * @return AgentInfo，找不到时返回 null */
    public static AgentInfo get(String name) {
        return agents.get(name);
    }

    /** 列出所有智能体 — 对应 TS AgentRegistry.list()
     * @return 智能体名称到 AgentInfo 的不可变映射 */
    public static Map<String, AgentInfo> list() {
        return Map.copyOf(agents);
    }

    /** 获取默认智能体 — 对应 TS AgentRegistry.defaultAgent
     * @return 默认的 "build" 智能体 */
    public static AgentInfo defaultAgent() {
        return agents.getOrDefault("build", agents.values().stream().findFirst().orElse(null));
    }

    /** 注册自定义智能体 — 对应 TS AgentRegistry.register
     * @param name 智能体名称
     * @param info 智能体配置 */
    public static void register(String name, AgentInfo info) {
        agents.put(name, info);
    }
}