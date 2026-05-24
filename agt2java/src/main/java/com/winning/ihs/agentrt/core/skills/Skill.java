package com.winning.ihs.agentrt.core.skills;


import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * 技能定义类 — 定义单个技能的名称、描述、内容、目录位置、选项、适用代理列表、隐藏标记和分类。
 */
public class Skill {

    private String name;                          // 技能名称
    private String description;                  // 技能描述
    private String content;                      // 技能正文内容
    private Path directory;                      // 技能所在目录路径
    private Map<String, String> options = Map.of(); // 技能选项映射
    private List<String> agents = List.of();     // 适用代理列表
    private boolean hidden = false;              // 是否隐藏（不对外展示）
    private String category;                     // 技能分类

    /** 创建技能实例 */
    public static Skill define(String name, String description, String content) {
        Skill skill = new Skill();
        skill.setName(name);
        skill.setDescription(description);
        skill.setContent(content);
        return skill;
    }

    public Skill() { }

    public String getName() { return this.name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public Path getDirectory() { return directory; }
    public void setDirectory(Path directory) { this.directory = directory; }
    public Map<String, String> getOptions() { return options; }
    public List<String> getAgents() { return agents; }
    public void setAgents(List<String> agents) { this.agents = agents; }
    public boolean isHidden() { return hidden; }
    public void setHidden(boolean hidden) { this.hidden = hidden; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
}