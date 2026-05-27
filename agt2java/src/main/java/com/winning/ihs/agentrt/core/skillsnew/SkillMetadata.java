package com.winning.ihs.agentrt.core.skillsnew;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 技能扩展元数据 — 不可变数据类，包含 12 个扩展字段。
 * 所有字段均有默认值，通过 Builder 构建。
 * 兼容 agentskills.io 官方标准：自定义字段统一放在 metadata 键内。
 */
public final class SkillMetadata {

    private final String category;
    private final String trigger;
    private final List<String> tags;
    private final int priority;
    private final String model;
    private final String modelFallback;
    private final List<String> modelCapability;
    private final List<String> requiresMcp;
    private final List<String> requiresSkill;
    private final boolean hidden;
    private final List<String> agents;
    private final String version;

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
    }

    private static List<String> copyOfList(List<String> list) {
        return list == null || list.isEmpty()
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(list));
    }

    // --- Getter 方法 ---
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

    // --- Builder ---
    public static Builder builder() { return new Builder(); }

    public static class Builder {
        private String category = null;
        private String trigger = null;
        private List<String> tags = Collections.emptyList();
        private int priority = 10;
        private String model = null;
        private String modelFallback = null;
        private List<String> modelCapability = Collections.emptyList();
        private List<String> requiresMcp = Collections.emptyList();
        private List<String> requiresSkill = Collections.emptyList();
        private boolean hidden = false;
        private List<String> agents = Collections.emptyList();
        private String version = null;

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
                + ", version=" + version + "}";
    }
}