package com.winning.ihs.agentrt.core.agents;

import java.util.List;

/**
       * 技能策略构建器，用于构造 SkillsPolicy 对象
       * 定义技能的允许、拒绝和需确认策略列表
 */
public class SkillsPolicyBuilder {
    private List<String> allow; // 允许使用的技能列表
    private List<String> deny; // 拒绝使用的技能列表
    private List<String> ask; // 需要用户确认后才能使用的技能列表

    /** 设置允许使用的技能列表 */
    public SkillsPolicyBuilder allow(List<String> allow) { this.allow = allow; return this; }
    /** 设置拒绝使用的技能列表 */
    public SkillsPolicyBuilder deny(List<String> deny) { this.deny = deny; return this; }
    /** 设置需要确认的技能列表 */
    public SkillsPolicyBuilder ask(List<String> ask) { this.ask = ask; return this; }
    /** 构建并返回 SkillsPolicy 对象 */
    public SkillsPolicy build() {
        SkillsPolicy sp = new SkillsPolicy();
        // 将允许、拒绝和确认列表设置到策略对象中
        sp.setAllow(allow); sp.setDeny(deny); sp.setAsk(ask);
        return sp;
    }
}