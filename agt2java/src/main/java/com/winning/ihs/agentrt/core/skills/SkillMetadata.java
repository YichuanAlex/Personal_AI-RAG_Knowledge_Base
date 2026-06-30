package com.winning.ihs.agentrt.core.skills;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 技能扩展元数据 — 不可变数据类，包含 13 个扩展字段。
 * <p>
 * <b>设计背景：</b>
 * 兼容 agentskills.io 官方标准 — 只有 name 和 description 是 SKILL.md 顶层字段，
 * 自定义扩展字段统一放在 YAML frontmatter 的 {@code metadata} 键内。
 * <p>
 * <b>降级兼容策略：</b>
 * 若 {@code metadata} 键不存在，SkillFileParser 从顶层降级读取 hidden/agents/category
 * （向后兼容旧格式 SKILL.md）。所有缺失字段使用 Builder 默认值。
 * <p>
 * <b>不可变保证：</b>
 * <ul>
 *   <li>所有字段声明为 final</li>
 *   <li>所有 List 字段通过 {@link #copyOfList} 包装为 unmodifiableList</li>
 *   <li>仅通过 Builder 构建，无 setter 方法</li>
 * </ul>
 * <p>
 * <b>字段总览（13 个）：</b>
 * <ul>
 *   <li>category — 技能分类（如 "clinical"），null 表示未分类</li>
 *   <li>trigger — 斜杠命令别名（如 "/mdt"），注册到 SlashSkillRegistry</li>
 *   <li>tags — 标签列表，搜索评分权重 2.5</li>
 *   <li>priority — 优先级 1~100，默认 10，影响搜索评分加权</li>
 *   <li>model — 推荐模型 ID，null 不限</li>
 *   <li>modelFallback — 备选模型 ID</li>
 *   <li>modelCapability — 模型能力要求列表</li>
 *   <li>requiresMcp — MCP 服务依赖列表</li>
 *   <li>requiresSkill — 前置技能依赖列表</li>
 *   <li>hidden — 是否在前端下拉框/列表 UI 隐藏（系统提示仍注入，AI 仍可用）</li>
 *   <li>enabled — 是否启用（false 时系统提示/slash 注册均不注入，AI 不可用）</li>
 *   <li>agents — 允许使用的代理白名单</li>
 *   <li>version — 版本号</li>
 *   <li>systemPrompt — 技能专属系统提示片段（始终注入层）</li>
 * </ul>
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

    // 是否在前端技能下拉框/列表 UI 中隐藏。hidden=true 时前端 /skill 列表不返回，
    // 但系统提示仍注入（AI 仍能回答"有哪些技能"并使用）。用于系统级辅助技能（如资源创建技能），
    // 避免污染用户下拉框但保留 AI 可用性。与其他资源体系（agent/doppel/seat）的 hidden 语义一致。
    private final boolean hidden;

    // 是否启用。enabled=false 时系统提示/slash 注册均不注入，AI 感知不到此技能（不可用）。
    // 默认 true。与其他资源体系（mcp/job/rest/dbs）的 enabled 语义一致。
    private final boolean enabled;

    // 允许使用此技能的代理名称列表。空列表表示所有代理可用
    private final List<String> agents;

    // 技能版本号，如 "1.0"。null 表示未指定
    private final String version;

    // 技能专属系统提示片段。非空时注入到 LLM 系统提示中（始终生效层）。
    // 与 content（按需注入）互补：systemPrompt 始终存在，content 仅 SkillTool 调用时注入。
    // 默认 null → 不注入任何技能专属片段
    private final String systemPrompt;

    /**
     * 私有构造 — 仅通过 Builder 构建。
     * 所有 List 字段通过 {@link #copyOfList} 包装为不可变列表，确保外部无法修改内部状态。
     */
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
        this.enabled = builder.enabled;
        this.agents = copyOfList(builder.agents);
        this.version = builder.version;
        this.systemPrompt = builder.systemPrompt;
    }

    /**
     * 列表防御性拷贝 — null 或空列表返回 {@link Collections#emptyList()}（零开销），
     * 非空列表返回 {@link Collections#unmodifiableList} 包装的副本（不可修改且与原始列表隔离）。
     *
     * @param list 原始列表（可能为 null）
     * @return 不可变列表副本
     */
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
    public boolean isEnabled() { return enabled; }
    public List<String> getAgents() { return agents; }
    public String getVersion() { return version; }
    public String getSystemPrompt() { return systemPrompt; }

    // --- Builder ---
    /** 创建 Builder — 所有字段使用默认值，按需覆盖 */
    public static Builder builder() { return new Builder(); }

    /**
     * SkillMetadata 构建器 — 所有字段有合理默认值，链式调用按需覆盖。
     * <p>
     * 默认值策略：
     * <ul>
     *   <li>category/trigger/model/modelFallback/version/systemPrompt → null（未设置）</li>
     *   <li>tags/modelCapability/requiresMcp/requiresSkill/agents → emptyList（无依赖/无限制）</li>
     *   <li>priority → 10（中等优先级）</li>
     *   <li>hidden → false（默认前端可见）</li>
     *   <li>enabled → true（默认启用）</li>
     * </ul>
     */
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
        private boolean hidden = false;          // 默认 false → 前端下拉框可见
        private boolean enabled = true;          // 默认 true → 启用（系统提示/slash 注册注入）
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
        public Builder enabled(boolean enabled) { this.enabled = enabled; return this; }
        public Builder agents(List<String> agents) { this.agents = agents; return this; }
        public Builder version(String version) { this.version = version; return this; }
        public Builder systemPrompt(String systemPrompt) { this.systemPrompt = systemPrompt; return this; }

        public SkillMetadata build() { return new SkillMetadata(this); }
    }

    /**
     * toString — 输出关键字段摘要用于调试日志。
     * systemPrompt 字段仅输出 "present" 或 "null"（避免日志中出现大段提示词文本）。
     */
    @Override
    public String toString() {
        return "SkillMetadata{category=" + category
                + ", trigger=" + trigger
                + ", tags=" + tags
                + ", priority=" + priority
                + ", model=" + model
                + ", modelFallback=" + modelFallback
                + ", hidden=" + hidden
                + ", enabled=" + enabled
                + ", agents=" + agents
                + ", version=" + version
                + ", systemPrompt=" + (systemPrompt != null ? "present" : "null") + "}";
    }
}