package com.winning.ihs.agentrt.core.skills;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Skill 文件解析器 — 解析 SKILL.md 文件的 YAML frontmatter 和内容。
 */
@Component
public class SkillFileParser {

    private static final Logger log = LoggerFactory.getLogger(SkillFileParser.class);

    /**
     * 加载单个 skill 文件并解析为 SkillInfo。
     */
    public void loadSkillFile(Path file, String bundleId, List<SkillService.SkillInfo> skills) {
        try {
            String raw = java.nio.file.Files.readString(file);
            FrontmatterResult fm = parseSkillFrontmatter(raw);

            SkillService.SkillInfo skill = new SkillService.SkillInfo();
            skill.name = fm.name != null ? fm.name : inferNameFromFile(file);

            if (fm.name != null && !fm.name.equals(inferNameFromFile(file))) {
                log.warn("Skill name mismatch at {}: frontmatter name '{}' != directory name '{}'",
                        file, fm.name, inferNameFromFile(file));
            }

            skill.bundleId = bundleId;
            skill.description = fm.description != null ? fm.description : extractDescriptionFallback(fm.bodyContent);
            skill.content = fm.bodyContent != null ? fm.bodyContent.trim() : raw.trim();
            skill.directory = file.getParent();
            skill.hidden = fm.hidden;
            skill.agents = fm.agents != null ? fm.agents : List.of();

            if (skill.name == null || skill.name.isEmpty()) {
                throw new SkillErrors.InvalidError(file.toString(), "Skill name is required in frontmatter or inferable from filename");
            }

            skills.add(skill);
        } catch (SkillErrors.InvalidError e) {
            log.warn("Invalid skill: {}", e.getMessage());
        } catch (Exception e) {
            log.warn("Failed to read skill file: {}", file, e);
        }
    }

    /**
     * 解析 SKILL.md 内容中的 YAML frontmatter — 提取技能元数据（名称、描述、隐藏标记等）。
     */
    public FrontmatterResult parseSkillFrontmatter(String content) {
        FrontmatterResult result = new FrontmatterResult();
        if (!content.startsWith("---")) {
            result.bodyContent = content;
            return result;
        }

        int end = content.indexOf("---", 3);
        if (end < 0) {
            result.bodyContent = content;
            return result;
        }

        String yamlStr = content.substring(3, end).trim();
        result.bodyContent = content.substring(end + 3).trim();

        try {
            Yaml yaml = new Yaml();
            Map<String, Object> data = yaml.load(yamlStr);
            if (data != null) {
                result.name = getString(data, "name");
                result.description = getString(data, "description");
                result.hidden = getBoolean(data, "hidden");
                result.agents = getList(data, "agents");
                result.category = getString(data, "category");
            }
        } catch (Exception e) {
            log.warn("Failed to parse frontmatter YAML: {}", e.getMessage());
        }

        return result;
    }

    /** 从文件路径推断技能名称 — SKILL.md 取父目录名，其他取去除后缀的文件名 */
    public String inferNameFromFile(Path file) {
        String fileName = file.getFileName().toString();
        if (fileName.equals("SKILL.md")) {
            return file.getParent().getFileName().toString();
        }
        return fileName.replace(".skill.md", "").replace(".md", "");
    }

    /** 提取描述的降级方案 — 从正文内容中提取第一个标题或首行作为描述 */
    public String extractDescriptionFallback(String content) {
        if (content == null) return "";
        for (String line : content.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.startsWith("#")) return trimmed.replaceFirst("^#+\\s*", "");
            return trimmed;
        }
        return "";
    }

    private static String getString(Map<String, Object> data, String key) {
        Object v = data.get(key);
        return v != null ? v.toString() : null;
    }

    private static boolean getBoolean(Map<String, Object> data, String key) {
        Object v = data.get(key);
        if (v == null) return false;
        if (v instanceof Boolean) return (Boolean) v;
        return "true".equalsIgnoreCase(v.toString());
    }

    private static List<String> getList(Map<String, Object> data, String key) {
        Object v = data.get(key);
        if (v instanceof List) {
            List<String> result = new ArrayList<>();
            for (Object item : (List<?>) v) {
                result.add(item.toString());
            }
            return result;
        }
        return null;
    }

    /**
     * Frontmatter 解析结果 — 包含从 YAML 头部提取的技能元数据。
     */
    public static class FrontmatterResult {
        public String name;          // 技能名称
        public String description;   // 技能描述
        public String bodyContent;   // frontmatter 之后的正文内容
        public boolean hidden;       // 是否隐藏
        public List<String> agents;  // 适用代理列表
        public String category;      // 技能分类
    }
}