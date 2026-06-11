package com.winning.ihs.agentrt.core.project;


import java.util.Map;

/**
 * 项目定义 — 与 TS project/Project.ts 1:1 对齐。
 *
 * TS Project 定义项目配置：
 * - id, name, directory, agents, models, settings
 *
 * Java 适配：结构化 1:1 对齐。
 */
public class Project {

    private String id; // 项目唯一标识
    private String name; // 项目名称
    private String directory; // 项目目录路径
    private String description; // 项目描述
    private String defaultAgent = "ask"; // 默认 Agent 名称，默认为 "ask"
    private String defaultModel; // 默认模型名称
    private Map<String, Object> settings = Map.of(); // 项目配置设置，键值对形式
    private boolean initialized = false; // 项目是否已初始化

    /** 无参构造器 */
    public Project() { }

    /** 全参数构造器 */
    public Project(String id, String name, String directory, String description, String defaultAgent, String defaultModel, Map<String, Object> settings, boolean initialized) {
        this.id = id;
        this.name = name;
        this.directory = directory;
        this.description = description;
        this.defaultAgent = defaultAgent;
        this.defaultModel = defaultModel;
        this.settings = settings;
        this.initialized = initialized;
    }

    public String getId() { return this.id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return this.name; }
    public void setName(String name) { this.name = name; }
    public String getDirectory() { return this.directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getDescription() { return this.description; }
    public void setDescription(String description) { this.description = description; }
    public String getDefaultAgent() { return this.defaultAgent; }
    public void setDefaultAgent(String defaultAgent) { this.defaultAgent = defaultAgent; }
    public String getDefaultModel() { return this.defaultModel; }
    public void setDefaultModel(String defaultModel) { this.defaultModel = defaultModel; }
    public Map<String, Object> getSettings() { return this.settings; }
    public void setSettings(Map<String, Object> settings) { this.settings = settings; }
    public boolean isInitialized() { return this.initialized; }
    public void setInitialized(boolean initialized) { this.initialized = initialized; }

    /** 检查项目是否就绪可用 — 与 TS Project 对齐 */
    public boolean isReady() {
        // 项目就绪条件：id 和 directory 不为空，且已初始化
        return id != null && directory != null && initialized;
    }

    /** 创建项目构建器 */
    public static Builder builder() { return new Builder(); }

    /** 项目构建器，支持链式调用设置各字段后构建 Project 对象 */
    public static class Builder {
        private String id; // 项目唯一标识
        private String name; // 项目名称
        private String directory; // 项目目录路径
        private String description; // 项目描述
        private String defaultAgent = "ask"; // 默认 Agent 名称
        private String defaultModel; // 默认模型名称
        private Map<String, Object> settings = Map.of(); // 项目配置设置
        private boolean initialized = false; // 项目是否已初始化

        public Builder id(String id) { this.id = id; return this; }
        public Builder name(String name) { this.name = name; return this; }
        public Builder directory(String directory) { this.directory = directory; return this; }
        public Builder description(String description) { this.description = description; return this; }
        public Builder defaultAgent(String defaultAgent) { this.defaultAgent = defaultAgent; return this; }
        public Builder defaultModel(String defaultModel) { this.defaultModel = defaultModel; return this; }
        public Builder settings(Map<String, Object> settings) { this.settings = settings; return this; }
        public Builder initialized(boolean initialized) { this.initialized = initialized; return this; }
        public Project build() { return new Project(id, name, directory, description, defaultAgent, defaultModel, settings, initialized); }
    }
}