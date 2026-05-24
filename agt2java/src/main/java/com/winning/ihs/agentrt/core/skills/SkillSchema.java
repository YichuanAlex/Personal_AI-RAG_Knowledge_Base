package com.winning.ihs.agentrt.core.skills;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * 技能 Schema 定义 — 包含 SkillInfo 和 SkillConfig 两个内部数据类。
 * SkillInfo: 技能的完整信息结构（名称、描述、内容、目录、代理列表、隐藏标记）。
 * SkillConfig: 技能配置结构（名称、描述、内容、目录、选项映射）。
 */
public class SkillSchema {

    /** 技能信息数据类 — 描述技能的完整元数据和内容 */
    public static class SkillInfo {
        private String name;                          // 技能名称
        private String description;                  // 技能描述
        private String content;                      // 技能正文内容
        private Path directory;                      // 技能所在目录路径
        private List<String> agents = List.of();     // 适用代理列表
        private boolean hidden = false;              // 是否隐藏

        public SkillInfo() { }

        public SkillInfo(String name) {
            this.name = name;
        }

        public String getName() { return this.name; }
        public void setName(String name) { this.name = name; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
        public Path getDirectory() { return directory; }
        public void setDirectory(Path directory) { this.directory = directory; }
        public List<String> getAgents() { return agents; }
        public void setAgents(List<String> agents) { this.agents = agents; }
        public boolean isHidden() { return hidden; }
        public void setHidden(boolean hidden) { this.hidden = hidden; }
    }

    /** 技能配置数据类 — 描述技能的配置选项 */
    public static class SkillConfig {
        private String name;                          // 技能名称
        private String description;                  // 技能描述
        private String content;                      // 技能正文内容
        private Path directory;                      // 技能所在目录路径
        private Map<String, String> options = Map.of(); // 技能选项映射

        public SkillConfig() { }

        public SkillConfig(String name) {
            this.name = name;
        }

        public String getName() { return this.name; }
        public void setName(String name) { this.name = name; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
        public Path getDirectory() { return directory; }
        public void setDirectory(Path directory) { this.directory = directory; }
        public Map<String, String> getOptions() { return options; }
        public void setOptions(Map<String, String> options) { this.options = options; }
    }
}
