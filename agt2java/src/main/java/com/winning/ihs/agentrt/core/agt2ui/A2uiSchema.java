package com.winning.ihs.agentrt.core.agt2ui;

/**
 * A2UI Schema 类型定义 — 对应 TS 端 agent/a2ui/A2uiSchema.ts 一对一映射。
 */
public class A2uiSchema {

    /** A2UI 资源 Schema — 定义资源元数据结构 */
    public static class A2uiResource {
        private String name;           // 资源名称
        private String type;           // 资源类型（json/yaml）
        private String description;    // 资源描述
        private String path;           // 资源路径

        public A2uiResource() { }  // 默认无参构造器

        /** 全属性构造器 */
        public A2uiResource(String name, String type, String description, String path) {
            this.name = name;
            this.type = type;
            this.description = description;
            this.path = path;
        }

        // --- getter/setter ---
        public String getName() { return this.name; }
        public void setName(String name) { this.name = name; }
        public String getType() { return this.type; }
        public void setType(String type) { this.type = type; }
        public String getDescription() { return this.description; }
        public void setDescription(String description) { this.description = description; }
        public String getPath() { return this.path; }
        public void setPath(String path) { this.path = path; }

        /** 创建 Builder 实例 */
        public static Builder builder() { return new Builder(); }

        /** A2uiResource 的建造者模式类 */
        public static class Builder {
            private String name;           // 资源名称
            private String type;           // 资源类型
            private String description;    // 资源描述
            private String path;           // 资源路径
            public Builder name(String name) { this.name = name; return this; }
            public Builder type(String type) { this.type = type; return this; }
            public Builder description(String description) { this.description = description; return this; }
            public Builder path(String path) { this.path = path; return this; }
            public A2uiResource build() { return new A2uiResource(name, type, description, path); }
        }
    }
}