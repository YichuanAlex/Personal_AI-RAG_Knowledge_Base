package com.winning.ihs.agentrt.core.skills;

import java.util.Objects;

/**
 * 技能核心数据类 — 封装一个技能的完整信息，包含 5 个基础字段 + SkillMetadata 扩展元数据。
 * <p>
 * 基础字段：name（唯一标识）、description（描述）、content（SKILL.md 正文）、directory（文件所在目录）、bundleId（所属 bundle）。
 * 扩展元数据：通过 SkillMetadata 承载 category/trigger/tags/priority/model 等 13 个可选字段。
 * <p>
 * 不可变设计：通过 Builder 模式构建，构建后所有字段不可修改。
 * equals/hashCode 基于 name + bundleId 判断唯一性。
 */
public final class SkillInfo {

    /** 技能唯一名称，来自 frontmatter 的 name 字段或从文件路径推断 */
    private final String name;
    /** 技能描述，来自 frontmatter 的 description 字段，降级从正文首行/首标题提取 */
    private final String description;
    /** SKILL.md 正文内容（去掉 frontmatter 后的 Markdown 部分），供 SkillTool 注入给 LLM */
    private final String content;
    /** SKILL.md 文件所在目录的绝对路径，用于定位技能附属资源文件 */
    private final String directory;
    /** 所属 bundle 标识（如 "ihs_mdt"），或来源标识（如 "project-.claude"、"global-.agents"） */
    private final String bundleId;
    /** 扩展元数据（category/trigger/tags/priority/model 等 13 个字段），永不为 null */
    private final SkillMetadata metadata;

    private SkillInfo(Builder builder) {
        this.name = builder.name;
        this.description = builder.description;
        this.content = builder.content;
        this.directory = builder.directory;
        this.bundleId = builder.bundleId;
        // metadata 为 null 时使用空元数据（全部默认值），避免调用方判空
        this.metadata = builder.metadata != null
                ? builder.metadata
                : SkillMetadata.builder().build();
    }

    // --- 基础字段 Getter ---
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getContent() { return content; }
    public String getDirectory() { return directory; }
    public String getBundleId() { return bundleId; }
    public SkillMetadata getMetadata() { return metadata; }

    // --- 快捷访问 metadata 字段（避免调用方写 info.getMetadata().getCategory() 的长链） ---
    /** 获取技能分类，等价于 metadata.getCategory() */
    public String getCategory() { return metadata.getCategory(); }
    /** 获取斜杠命令触发别名，等价于 metadata.getTrigger() */
    public String getTrigger() { return metadata.getTrigger(); }
    /** 判断技能是否在前端下拉框隐藏（系统提示仍注入），等价于 metadata.isHidden() */
    public boolean isHidden() { return metadata.isHidden(); }

    /** 判断技能是否启用（false 时系统提示/slash 注册不注入），等价于 metadata.isEnabled() */
    public boolean isEnabled() { return metadata.isEnabled(); }
    /** 获取技能优先级（1~100），等价于 metadata.getPriority() */
    public int getPriority() { return metadata.getPriority(); }

    /** equals 基于 name + bundleId 判断唯一性 — 同名同 bundle 的技能视为重复 */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SkillInfo)) return false;
        SkillInfo that = (SkillInfo) o;
        return Objects.equals(name, that.name)
                && Objects.equals(bundleId, that.bundleId);
    }

    /** hashCode 与 equals 对齐，基于 name + bundleId */
    @Override
    public int hashCode() {
        return Objects.hash(name, bundleId);
    }

    @Override
    public String toString() {
        return "SkillInfo{name=" + name
                + ", description=" + description
                + ", bundleId=" + bundleId
                + ", category=" + metadata.getCategory()
                + ", trigger=" + metadata.getTrigger()
                + ", hidden=" + metadata.isHidden()
                + ", enabled=" + metadata.isEnabled()
                + ", priority=" + metadata.getPriority()
                + "}";
    }

    // --- Builder 模式 ---
    public static Builder builder() { return new Builder(); }

    /**
     * SkillInfo 构建器 — 链式设置字段后调用 build() 生成不可变实例。
     * 唯一必填字段是 name，其余字段有合理默认值（description/content 为 null，metadata 为全默认）。
     */
    public static class Builder {
        private String name;
        private String description;
        private String content;
        private String directory;
        private String bundleId;
        private SkillMetadata metadata;

        public Builder name(String name) { this.name = name; return this; }
        public Builder description(String description) { this.description = description; return this; }
        public Builder content(String content) { this.content = content; return this; }
        public Builder directory(String directory) { this.directory = directory; return this; }
        public Builder bundleId(String bundleId) { this.bundleId = bundleId; return this; }
        public Builder metadata(SkillMetadata metadata) { this.metadata = metadata; return this; }

        public SkillInfo build() { return new SkillInfo(this); }
    }
}