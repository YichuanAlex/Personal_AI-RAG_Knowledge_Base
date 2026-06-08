package com.winning.ihs.agentrt.core.agents;

import java.util.Map;

/**
   * Agent registry
   * manages the collection of registered agents:
   * - Scans .agentrt/agent/*.md files for custom agent definitions
   * - Merges with AgentDefaults for built-in agents
   * - Provides get(name), list(), defaultAgent()
   * Java adaptation: AgentService.java currently handles agent scanning
   * ; will delegate to AgentService
   * for .md file scanning
 */
public class AgentRegistry {

    /** 注册表状态 — 内置 + 自定义智能体 */
    private static final Map<String, AgentInfo> agents = new java.util.concurrent.ConcurrentHashMap<>();

    public static void init() {
        // 加载内置智能体
        Map<String, AgentInfo> defaults = AgentDefaults.buildMap();
        agents.putAll(defaults);
    }

    /**
       * 根据名称获取智能体
       * @param name 智能体名称
     * @return AgentInfo，找不到时返回 null */
    public static AgentInfo get(String name) {
        return agents.get(name);
    }

    public static Map<String, AgentInfo> list() {
        return Map.copyOf(agents);
    }

    public static AgentInfo defaultAgent() {
        return agents.getOrDefault("build", agents.values().stream().findFirst().orElse(null));
    }

    /**
       * 注册自定义智能体
       * @param name 智能体名称
     * @param info 智能体配置 */
    public static void register(String name, AgentInfo info) {
        agents.put(name, info);
    }
}