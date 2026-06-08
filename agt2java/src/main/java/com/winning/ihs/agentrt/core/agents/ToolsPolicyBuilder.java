package com.winning.ihs.agentrt.core.agents;

import java.util.List;

/**
       * 工具策略构建器，用于构造 ToolsPolicy 对象
       * 定义工具的允许、拒绝和需确认策略列表
 */
public class ToolsPolicyBuilder {
    private List<String> allow; // 允许使用的工具列表
    private List<String> deny; // 拒绝使用的工具列表
    private List<String> ask; // 需要用户确认后才能使用的工具列表

    /** 设置允许使用的工具列表 */
    public ToolsPolicyBuilder allow(List<String> allow) { this.allow = allow; return this; }
    /** 设置拒绝使用的工具列表 */
    public ToolsPolicyBuilder deny(List<String> deny) { this.deny = deny; return this; }
    /** 设置需要确认的工具列表 */
    public ToolsPolicyBuilder ask(List<String> ask) { this.ask = ask; return this; }
    /** 构建并返回 ToolsPolicy 对象 */
    public ToolsPolicy build() {
        ToolsPolicy tp = new ToolsPolicy();
        // 将允许、拒绝和确认列表设置到策略对象中
        tp.setAllow(allow); tp.setDeny(deny); tp.setAsk(ask);
        return tp;
    }
}