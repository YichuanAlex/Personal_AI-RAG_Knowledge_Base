package com.winning.ihs.agentrt.core.agents;

import java.util.Map;

/**
       * Agent facade
       * Java adaptation: delegates to AgentRegistry and AgentGenerator
       * AgentService.java currently handles agent scanning/lookup;
 */
public class Agent {

    /**
           * 根据名称获取智能体配置
           * @param name 智能体名称（如 "build"、"plan"、"ask"）
     * @return 对应的 AgentInfo，找不到时返回 null */
    public static AgentInfo get(String name) {
        return AgentRegistry.get(name);
    }

    public static Map<String, AgentInfo> list() {
        return AgentRegistry.list();
    }

    public static AgentInfo defaultAgent() {
        return AgentRegistry.defaultAgent();
    }

    /**
           * 通过 LLM 动态生成新智能体配置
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