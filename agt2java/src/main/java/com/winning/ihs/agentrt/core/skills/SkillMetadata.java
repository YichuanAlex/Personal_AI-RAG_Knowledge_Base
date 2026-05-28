package com.winning.ihs.agentrt.core.skills;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 技能扩展元数据 — 不可变数据类，包含 12 个扩展字段。
 *
 * 兼容 agentskills.io 官方标准：只有 name 和 description 是顶层字段，
 * 自定义扩展字段统一放在 SKILL.md YAML frontmatter 的 metadata 键内。
 *
 * 降级兼容：若 metadata 键不存在，则从顶层降级读取 hidden/agents/category。
 * 所有缺失字段使用默认值（详见 Builder 内注释）。
 *
 * 通过 Builder 模式构建，构建后不可修改。
 */
public final class SkillMetadata {

    // 技能分类，如 "clinical"、"devops"。默认 null 表示未分类
    private final String category;

    // Slash 命令触发别名，如 "/mdt"。同时用作 SlashSkillRegistry 的命令注册键
    private final String trigger;

    // 技能标签列表，用于 SkillSearchTool 搜索评分（权重 2.5）
    private final List<String> tags;

    // 技能优先级，1~100，数值越小优先级越高。默认 10，影响搜索评分加权
    private final int priority;

    // 推荐使用的模型 ID，如 "claude-sonnet"。null 表示不限模型
    private final String model;

    // 模型不可用时的备选模型 ID。null 表示无备选
    private final String modelFallback;

    // 模型能力要求列表，如 ["code", "vision"]。空列表表示无特殊要求
    private final List<String> modelCapability;

    // 执行前必须可用的 MCP 服务列表，如 ["chrome-devtools"]
    private final List<String> requiresMcp;

    // 执行前必须加载的其他技能列表，如 ["agentrt-devctl"]
    private final List<String> requiresSkill;

    // 是否在系统提示中隐藏此技能（仍可通过 SkillTool 精确加载）
    private final boolean hidden;

    // 允许使用此技能的代理名称列表。空列表表示所有代理可用
    private final List<String> agents;

    // 技能版本号，如 "1.0"。null 表示未指定
    private final String version;

    // 技能专属系统提示片段。非空时注入到 LLM 系统提示中（始终生效层）。
    // 与 content（按需注入）互补：systemPrompt 始终存在，content 仅 SkillTool 调用时注入。
    // 默认 null → 不注入任何技能专属片段
    private final String systemPrompt;

    private SkillMetadata(Builder builder) {
        this.category = builder.category;
        this.trigger = builder.trigger;
        this.tags = copyOfList(builder.tags);
        this.priority = builder.priority;
        this.model = builder.model;
        this.modelFallback = builder.modelFallback;
        this.modelCapability = copyOfList(builder.modelCapability);
        this.requiresMcp = copyOfList(builder.requiresMcp);
        this.requiresSkill = copyOfList(builder.requiresSkill);
        this.hidden = builder.hidden;
        this.agents = copyOfList(builder.agents);
        this.version = builder.version;
        this.systemPrompt = builder.systemPrompt;
    }

    private static List<String> copyOfList(List<String> list) {
        return list == null || list.isEmpty()
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(list));
    }

    // --- Getter ---
    public String getCategory() { return category; }
    public String getTrigger() { return trigger; }
    public List<String> getTags() { return tags; }
    public int getPriority() { return priority; }
    public String getModel() { return model; }
    public String getModelFallback() { return modelFallback; }
    public List<String> getModelCapability() { return modelCapability; }
    public List<String> getRequiresMcp() { return requiresMcp; }
    public List<String> getRequiresSkill() { return requiresSkill; }
    public boolean isHidden() { return hidden; }
    public List<String> getAgents() { return agents; }
    public String getVersion() { return version; }
    public String getSystemPrompt() { return systemPrompt; }

    // --- Builder ---
    public static Builder builder() { return new Builder(); }

    public static class Builder {
        private String category = null;          // 默认 null → 未分类，归入 "uncategorized"
        private String trigger = null;           // 默认 null → 无 slash 命令别名
        private List<String> tags = Collections.emptyList();      // 默认空 → 无标签
        private int priority = 10;               // 默认 10 → 中等优先级
        private String model = null;             // 默认 null → 不限模型
        private String modelFallback = null;     // 默认 null → 无备选模型
        private List<String> modelCapability = Collections.emptyList();  // 默认空 → 无能力要求
        private List<String> requiresMcp = Collections.emptyList();     // 默认空 → 无 MCP 依赖
        private List<String> requiresSkill = Collections.emptyList();   // 默认空 → 无技能依赖
        private boolean hidden = false;          // 默认 false → 不隐藏
        private List<String> agents = Collections.emptyList();         // 默认空 → 所有代理可用
        private String version = null;           // 默认 null → 未指定版本
        private String systemPrompt = null;     // 默认 null → 不注入技能专属系统提示

        public Builder category(String category) { this.category = category; return this; }
        public Builder trigger(String trigger) { this.trigger = trigger; return this; }
        public Builder tags(List<String> tags) { this.tags = tags; return this; }
        public Builder priority(int priority) { this.priority = priority; return this; }
        public Builder model(String model) { this.model = model; return this; }
        public Builder modelFallback(String modelFallback) { this.modelFallback = modelFallback; return this; }
        public Builder modelCapability(List<String> modelCapability) { this.modelCapability = modelCapability; return this; }
        public Builder requiresMcp(List<String> requiresMcp) { this.requiresMcp = requiresMcp; return this; }
        public Builder requiresSkill(List<String> requiresSkill) { this.requiresSkill = requiresSkill; return this; }
        public Builder hidden(boolean hidden) { this.hidden = hidden; return this; }
        public Builder agents(List<String> agents) { this.agents = agents; return this; }
        public Builder version(String version) { this.version = version; return this; }
        public Builder systemPrompt(String systemPrompt) { this.systemPrompt = systemPrompt; return this; }

        public SkillMetadata build() { return new SkillMetadata(this); }
    }

    @Override
    public String toString() {
        return "SkillMetadata{category=" + category
                + ", trigger=" + trigger
                + ", tags=" + tags
                + ", priority=" + priority
                + ", model=" + model
                + ", modelFallback=" + modelFallback
                + ", hidden=" + hidden
                + ", agents=" + agents
                + ", version=" + version
                + ", systemPrompt=" + (systemPrompt != null ? "present" : "null") + "}";
    }
}