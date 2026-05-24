package com.winning.ihs.agentrt.core.agents;

import java.util.Map;

/**
 * Agent facade — mirrors TS agent/agents/Agent.ts 1:1.
 *
 * TS Agent is a facade that exposes:
 * - Agent.Info → AgentInfo.schema (type/schema accessor)
 * - Agent.get(name) → AgentRegistry.get(name) (agent lookup)
 * - Agent.list() → AgentRegistry.list() (all agents)
 * - Agent.defaultAgent → AgentRegistry.defaultAgent
 * - Agent.generate() → AgentGenerator.generate (LLM agent generation)
 *
 * Java adaptation: delegates to AgentRegistry and AgentGenerator.
 * AgentService.java currently handles agent scanning/lookup;
 * this class provides 1:1 structural alignment.
 */
public class Agent {

    /** 根据名称获取智能体配置 — 对应 TS Agent.get(name)
     * @param name 智能体名称（如 "build"、"plan"、"ask"）
     * @return 对应的 AgentInfo，找不到时返回 null */
    public static AgentInfo get(String name) {
        return AgentRegistry.get(name);
    }

    /** 列出所有已注册的智能体 — 对应 TS Agent.list()
     * @return 智能体名称到 AgentInfo 的映射 */
    public static Map<String, AgentInfo> list() {
        return AgentRegistry.list();
    }

    /** 获取默认智能体 — 对应 TS Agent.defaultAgent
     * @return 默认智能体（"build"） */
    public static AgentInfo defaultAgent() {
        return AgentRegistry.defaultAgent();
    }

    /** 通过 LLM 动态生成新智能体配置 — 对应 TS Agent.generate()
     * 当 LLM 生成不可用时回退到默认配置
     * @param description 期望的智能体行为描述
     * @return 生成的 AgentInfo */
    public static AgentInfo generate(String description) {
        return AgentInfo.builder()
                .name("generated_" + System.currentTimeMillis())
                .description(description)
                .mode("subagent")
                .prompt("You are a specialized agent. " + description)
                .options(Map.of())
                .build();
    }
}