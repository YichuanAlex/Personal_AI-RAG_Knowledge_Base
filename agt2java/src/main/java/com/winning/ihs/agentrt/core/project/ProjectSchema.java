package com.winning.ihs.agentrt.core.project;

import com.winning.ihs.agentrt.base.model.ProjectInfo;

import java.util.Map;

/**
 * 项目 Schema 定义 — 对应 TS 端 project/ProjectSchema.ts。
 * ProjectInfo / Icon / Commands / TimeInfo 已迁移到 base.model.ProjectInfo。
 */
public class ProjectSchema {

    /** 类型别名：保持向后兼容，ProjectSchema.ProjectInfo 等同于 base.model.ProjectInfo */
    // NOTE: 已弃用嵌套类，统一使用 com.winning.ihs.agentrt.base.model.ProjectInfo

    /** 创建项目请求 */
    public static class ProjectCreateRequest {
        private String name;
        private String directory;

        public ProjectCreateRequest() { }

        public ProjectCreateRequest(String name) {
            this.name = name;
        }

        public String getName() { return this.name; }
        public void setName(String name) { this.name = name; }
        public String getDirectory() { return directory; }
        public void setDirectory(String directory) { this.directory = directory; }
    }

    /** 项目配置 */
    public static class ProjectConfig {
        private String defaultAgent;
        private String defaultModel;
        private Map<String, Object> settings = Map.of();

        public ProjectConfig() { }

        public ProjectConfig(String defaultAgent) {
            this.defaultAgent = defaultAgent;
        }

        public String getDefaultAgent() { return this.defaultAgent; }
        public void setDefaultAgent(String defaultAgent) { this.defaultAgent = defaultAgent; }
        public String getDefaultModel() { return defaultModel; }
        public void setDefaultModel(String defaultModel) { this.defaultModel = defaultModel; }
        public Map<String, Object> getSettings() { return settings; }
        public void setSettings(Map<String, Object> settings) { this.settings = settings; }
    }
}
