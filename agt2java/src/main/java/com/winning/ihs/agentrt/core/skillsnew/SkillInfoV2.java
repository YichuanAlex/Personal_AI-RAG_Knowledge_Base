package com.winning.ihs.agentrt.core.skillsnew;

import java.util.Objects;

/**
 * 技能核心数据类 — 5 个基础字段 + SkillMetadata 扩展元数据。
 * 不可变，通过 Builder 构建。
 */
public final class SkillInfoV2 {

    private final String name;
    private final String description;
    private final String content;
    private final String directory;
    private final String bundleId;
    private final SkillMetadata metadata;

    private SkillInfoV2(Builder builder) {
        this.name = builder.name;
        this.description = builder.description;
        this.content = builder.content;
        this.directory = builder.directory;
        this.bundleId = builder.bundleId;
        this.metadata = builder.metadata != null
                ? builder.metadata
                : SkillMetadata.builder().build();
    }

    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getContent() { return content; }
    public String getDirectory() { return directory; }
    public String getBundleId() { return bundleId; }
    public SkillMetadata getMetadata() { return metadata; }

    // 快捷访问 metadata 字段
    public String getCategory() { return metadata.getCategory(); }
    public String getTrigger() { return metadata.getTrigger(); }
    public boolean isHidden() { return metadata.isHidden(); }
    public int getPriority() { return metadata.getPriority(); }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SkillInfoV2)) return false;
        SkillInfoV2 that = (SkillInfoV2) o;
        return Objects.equals(name, that.name)
                && Objects.equals(bundleId, that.bundleId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, bundleId);
    }

    @Override
    public String toString() {
        return "SkillInfoV2{name=" + name
                + ", description=" + description
                + ", bundleId=" + bundleId
                + ", category=" + metadata.getCategory()
                + ", trigger=" + metadata.getTrigger()
                + ", hidden=" + metadata.isHidden()
                + ", priority=" + metadata.getPriority()
                + "}";
    }

    // --- Builder ---
    public static Builder builder() { return new Builder(); }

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

        public SkillInfoV2 build() { return new SkillInfoV2(this); }
    }
}