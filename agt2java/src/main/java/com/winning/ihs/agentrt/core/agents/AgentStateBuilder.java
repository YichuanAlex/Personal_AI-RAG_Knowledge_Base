package com.winning.ihs.agentrt.core.agents;

import com.winning.ihs.agentrt.core.storage.ToolResultStorage;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.AgentConfig;

import java.util.Map;

/**
    * Agent state builder
    * TS AgentStateBuilder.buildState():
    * 1. Load Config, Skill.dirs()
    * 2. Build default and user permission rulesets (Permiss.fromConfig)
    * 3. Call AgentDefaults.buildMap(defaults, user)
    * 4. Apply user config overrides (applyUserConfig)
    * 5. Ensure truncate allowed (ensureTruncateAllowed)
    * 6. Ensure MCP ask permissions (ensureAskMcpToolPermissions)
    * Java adaptation: uses AgentRTProperties for config and AgentDefaults
    * for built-in agents. User overrides come from AgentOverrideConfig entries
 */
public class AgentStateBuilder {

    /**
       * 构建完整的智能体状态
       * @param properties AgentRT 配置属性
     * @return 包含完整权限配置的智能体名称→AgentInfo 映射 */
    public static Map<String, AgentInfo> buildState(AgentRTProp properties) {
        // 步骤1：构建默认智能体
        Map<String, AgentInfo> state = AgentDefaults.buildMap();

        // 步骤2：应用用户配置覆盖
        if (properties != null && properties.getAgent() != null) {
            for (Map.Entry<String, AgentConfig> entry : properties.getAgent().entrySet()) {
                String agentName = entry.getKey();
                AgentConfig override = entry.getValue();

                // 禁用智能体
                if (override != null && !override.isEnable()) {
                    state.remove(agentName);
                }
            }
        }

        // 步骤3：确保所有智能体允许截断输出
        ensureTruncateAllowed(state);

        return state;
    }

    /**
       * 确保截断输出路径被允许
       * 对 deny("*") 的智能体强制将 Truncate.GLOB 加入 allow 列表
     * 以保证智能体可以读取截断的工具输出文件 */
    private static void ensureTruncateAllowed(Map<String, AgentInfo> state) {
        for (AgentInfo agent : state.values()) {
            if (agent.getTools() != null && agent.getTools().getDeny() != null
                    && agent.getTools().getDeny().contains("*")) {
                // 将 Truncate.GLOB 加入 deny("*") 智能体的 allow 列表
                java.util.List<String> allow = agent.getTools().getAllow() != null
                        ? new java.util.ArrayList<>(agent.getTools().getAllow())
                        : new java.util.ArrayList<>();
                allow.add(ToolResultStorage.getGlob());
                agent.getTools().setAllow(allow);
            }
        }
    }
}