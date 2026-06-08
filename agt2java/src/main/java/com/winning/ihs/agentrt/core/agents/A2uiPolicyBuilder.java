package com.winning.ihs.agentrt.core.agents;

import java.util.List;

/**
       * A2UI 交互策略构建器，用于构造 A2uiPolicy 对象
       * 定义 Agent 与用户界面交互的允许、拒绝和需确认策略列表
 */
public class A2uiPolicyBuilder {
    private List<String> allow; // 允许的 UI 交互操作列表
    private List<String> deny; // 拒绝的 UI 交互操作列表
    private List<String> ask; // 需要用户确认的 UI 交互操作列表

    /** 设置允许的 UI 交互操作列表 */
    public A2uiPolicyBuilder allow(List<String> allow) { this.allow = allow; return this; }
    /** 设置拒绝的 UI 交互操作列表 */
    public A2uiPolicyBuilder deny(List<String> deny) { this.deny = deny; return this; }
    /** 设置需要确认的 UI 交互操作列表 */
    public A2uiPolicyBuilder ask(List<String> ask) { this.ask = ask; return this; }
    /** 构建并返回 A2uiPolicy 对象 */
    public A2uiPolicy build() {
        A2uiPolicy ap = new A2uiPolicy();
        // 将允许、拒绝和确认列表设置到策略对象中
        ap.setAllow(allow); ap.setDeny(deny); ap.setAsk(ask);
        return ap;
    }
}