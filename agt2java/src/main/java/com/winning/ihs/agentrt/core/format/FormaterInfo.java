package com.winning.ihs.agentrt.core.format;

/**
 * 格式化器信息定义 — 描述一个已注册的格式化器。
 */
public class FormaterInfo {
    private String id;              // 格式化器唯一标识
    private String name;            // 格式化器名称
    private String language;        // 目标语言
    private int priority = 0;       // 优先级（默认0）

    /** 默认无参构造器 */
    public FormaterInfo() {}

    /** 全属性构造器 */
    public FormaterInfo(String id, String name, String language, int priority) {
        this.id = id;
        this.name = name;
        this.language = language;
        this.priority = priority;
    }

    // --- getter/setter ---
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public int getPriority() { return priority; }
    public void setPriority(int priority) { this.priority = priority; }

    /** 创建 Builder 实例 */
    public static Builder builder() { return new Builder(); }

    /** FormaterInfo 的建造者模式类 */
    public static class Builder {
        private String id;              // 格式化器唯一标识
        private String name;            // 格式化器名称
        private String language;        // 目标语言
        private int priority = 0;       // 优先级

        public Builder id(String id) { this.id = id; return this; }
        public Builder name(String name) { this.name = name; return this; }
        public Builder language(String language) { this.language = language; return this; }
        public Builder priority(int priority) { this.priority = priority; return this; }

        public FormaterInfo build() { return new FormaterInfo(id, name, language, priority); }
    }
}