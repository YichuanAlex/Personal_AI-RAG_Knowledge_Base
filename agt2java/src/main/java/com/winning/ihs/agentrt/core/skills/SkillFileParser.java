package com.winning.ihs.agentrt.core.skills;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 技能文件解析器 V2 — 解析 SKILL.md 的 YAML frontmatter + metadata 扩展字段。
 *
 * 降级兼容策略：
 * 1. yamlData 有 metadata 键且值是 Map → 从 metadata 内提取全部扩展字段
 * 2. 无 metadata 键 → 从顶层降级读取 hidden/agents/category
 * 3. metadata 存在时，顶层 hidden/agents/category 不读取（metadata 内优先）
 * 4. 所有缺失字段用 SkillMetadata 默认值
 */
@Component
public class SkillFileParser {

    private static final Logger log = LoggerFactory.getLogger(SkillFileParser.class);
    private final Yaml yaml = new Yaml();

    /**
     * 从文件路径加载技能，解析为 SkillInfo。
     */
    public SkillInfo loadSkillFile(Path file, String bundleId) {
        String raw;
        try {
            raw = Files.readString(file);
        } catch (Exception e) {
            throw new SkillErrors.InvalidError(file.toString(), "无法读取文件: " + e.getMessage());
        }

        FrontmatterResult fm = parseFrontmatter(raw);

        String name = fm.name != null ? fm.name : inferNameFromFile(file);
        if (name == null || name.isEmpty()) {
            throw new SkillErrors.InvalidError(file.toString(), "技能名称在 frontmatter 或文件路径中缺失");
        }

        String inferred = inferNameFromFile(file);
        if (fm.name != null && !fm.name.equals(inferred)) {
            throw new SkillErrors.NameMismatchError(file.toString(), inferred, fm.name);
        }

        String description = fm.description != null
                ? fm.description
                : extractDescriptionFallback(fm.bodyContent);

        String content = fm.bodyContent != null ? fm.bodyContent.trim() : raw.trim();

        return SkillInfo.builder()
                .name(name)
                .description(description)
                .content(content)
                .directory(file.getParent() != null ? file.getParent().toString() : null)
                .bundleId(bundleId)
                .metadata(fm.metadata)
                .build();
    }

    /**
     * 解析 frontmatter，返回基础字段 + SkillMetadata。
     */
    public FrontmatterResult parseFrontmatter(String raw) {
        FrontmatterResult result = new FrontmatterResult();

        if (!raw.startsWith("---")) {
            result.bodyContent = raw;
            result.metadata = SkillMetadata.builder().build();
            return result;
        }

        int end = raw.indexOf("---", 3);
        if (end < 0) {
            result.bodyContent = raw;
            result.metadata = SkillMetadata.builder().build();
            return result;
        }

        String yamlStr = raw.substring(3, end).trim();
        result.bodyContent = raw.substring(end + 3).trim();

        try {
            Map<String, Object> data = yaml.load(yamlStr);
            if (data == null) {
                result.metadata = SkillMetadata.builder().build();
                return result;
            }

            result.name = getString(data, "name");
            result.description = getString(data, "description");

            // 解析 metadata 扩展字段（核心降级逻辑）
            result.metadata = parseMetadata(data);

        } catch (Exception e) {
            log.warn("YAML frontmatter 解析失败: {}", e.getMessage());
            result.metadata = SkillMetadata.builder().build();
        }

        return result;
    }

    /**
     * 从 yamlData 解析 metadata — 实现降级兼容策略。
     */
    private SkillMetadata parseMetadata(Map<String, Object> data) {
        Object metaObj = data.get("metadata");
        Map<String, Object> metaMap = null;

        // 情况 1 & 3：metadata 键存在且是 Map → 从 metadata 内提取
        if (metaObj instanceof Map) {
            metaMap = (Map<String, Object>) metaObj;
        }

        SkillMetadata.Builder builder = SkillMetadata.builder();

        if (metaMap != null) {
            // metadata 内优先
            builder.category(getString(metaMap, "category"));
            builder.trigger(getString(metaMap, "trigger"));
            builder.tags(getList(metaMap, "tags"));
            builder.priority(getInt(metaMap, "priority", 10));
            builder.model(getString(metaMap, "model"));
            builder.modelFallback(getString(metaMap, "model_fallback"));
            builder.modelCapability(getList(metaMap, "model_capability"));
            builder.requiresMcp(getList(metaMap, "requires_mcp"));
            builder.requiresSkill(getList(metaMap, "requires_skill"));
            builder.hidden(getBoolean(metaMap, "hidden"));
            builder.agents(getList(metaMap, "agents"));
            builder.version(getString(metaMap, "version"));
            builder.systemPrompt(getString(metaMap, "system_prompt"));
        } else {
            // 情况 2：无 metadata 键 → 从顶层降级读取
            builder.category(getString(data, "category"));
            builder.hidden(getBoolean(data, "hidden"));
            builder.agents(getList(data, "agents"));
            // 顶层无 trigger/tags/priority/model 等字段，使用默认值
        }

        return builder.build();
    }

    /** 从文件路径推断技能名称 */
    public String inferNameFromFile(Path file) {
        String fileName = file.getFileName().toString();
        if ("SKILL.md".equals(fileName)) {
            Path parent = file.getParent();
            return parent != null ? parent.getFileName().toString() : null;
        }
        return fileName.replace(".skill.md", "").replace(".md", "");
    }

    /** 描述降级：从正文第一个标题或首行提取 */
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

    // --- YAML 辅助方法 ---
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

    private static int getInt(Map<String, Object> data, String key, int defaultVal) {
        Object v = data.get(key);
        if (v == null) return defaultVal;
        if (v instanceof Number) return ((Number) v).intValue();
        try { return Integer.parseInt(v.toString()); } catch (NumberFormatException e) { return defaultVal; }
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
        return Collections.emptyList();
    }

    /**
     * Frontmatter 解析结果 V2。
     */
    public static class FrontmatterResult {
        public String name;
        public String description;
        public String bodyContent;
        public SkillMetadata metadata;
    }
}