package com.winning.ihs.agentrt.core.agents;

import java.util.List;
import java.util.Map;

/**
       * MCP 工具策略构建器，用于构造 McpPolicy 对象
       * 按 MCP 服务端名称分组定义工具的允许、拒绝和需确认策略
       * key 为 MCP 服务端名称，value 为该服务端下的工具名称列表
 */
public class McpPolicyBuilder {
    private Map<String, List<String>> allow; // 允许使用的 MCP 工具映射（服务端名 -> 工具名列表）
    private Map<String, List<String>> deny; // 拒绝使用的 MCP 工具映射
    private Map<String, List<String>> ask; // 需要确认的 MCP 工具映射

    /** 设置允许使用的 MCP 工具映射 */
    public McpPolicyBuilder allow(Map<String, List<String>> allow) { this.allow = allow; return this; }
    /** 设置拒绝使用的 MCP 工具映射 */
    public McpPolicyBuilder deny(Map<String, List<String>> deny) { this.deny = deny; return this; }
    /** 设置需要确认的 MCP 工具映射 */
    public McpPolicyBuilder ask(Map<String, List<String>> ask) { this.ask = ask; return this; }
    /** 构建并返回 McpPolicy 对象 */
    public McpPolicy build() {
        McpPolicy mp = new McpPolicy();
        // 将允许、拒绝和确认映射设置到策略对象中
        mp.setAllow(allow); mp.setDeny(deny); mp.setAsk(ask);
        return mp;
    }
}