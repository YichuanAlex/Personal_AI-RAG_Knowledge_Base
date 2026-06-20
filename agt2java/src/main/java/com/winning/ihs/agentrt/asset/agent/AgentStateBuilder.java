package com.winning.ihs.agentrt.asset.agent;

import com.winning.ihs.agentrt.asset.builtin.AgentDefaults;
import com.winning.ihs.agentrt.core.storage.ToolResultStorage;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.AgentConfig;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Agent state builder — mirrors TS agent/agents/AgentStateBuilder.ts 1:1.
 */
public class AgentStateBuilder {

    /** 构建完整的内置智能体运行时状态。 */
    public static Map<String, Agent> buildState(AgentRTProp properties) {
        Map<String, Agent> state = new LinkedHashMap<>(AgentDefaults.buildMap());

        if (properties != null && properties.getAgent() != null) {
            for (Map.Entry<String, AgentConfig> entry : properties.getAgent().entrySet()) {
                String agentName = entry.getKey();
                AgentConfig override = entry.getValue();
                if (override != null && !override.isEnable()) {
                    state.remove(agentName);
                }
            }
        }

        ensureTruncateAllowed(state);
        return state;
    }

    /** 供 {@link AgentService} 扫描注册表使用的配置快照。 */
    public static Map<String, AgentInfo> buildInfoState(AgentRTProp properties) {
        Map<String, AgentInfo> infos = new LinkedHashMap<>();
        for (Agent agent : buildState(properties).values()) {
            infos.put(agent.name(), agent.info());
        }
        return infos;
    }

    private static void ensureTruncateAllowed(Map<String, Agent> state) {
        for (Agent agent : state.values()) {
            AgentInfo info = agent.info();
            if (info.getTools() != null && info.getTools().getDeny() != null
                    && info.getTools().getDeny().contains("*")) {
                java.util.List<String> allow = info.getTools().getAllow() != null
                        ? new java.util.ArrayList<>(info.getTools().getAllow())
                        : new java.util.ArrayList<>();
                allow.add(ToolResultStorage.getGlob());
                info.getTools().setAllow(allow);
            }
        }
    }
}
