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
 * 技能文件解析器 — 解析 SKILL.md 的 YAML frontmatter 和 metadata 扩展字段，生成 SkillInfo。
 * <p>
 * SKILL.md 文件格式：
 * <pre>
 * ---
 * name: my-skill
 * description: 技能描述
 * metadata:
 *   category: clinical
 *   trigger: /mdt
 *   tags: [mcp, browser]
 *   priority: 5
 *   model: claude-sonnet
 *   requires_mcp: [chrome-devtools]
 *   requires_skill: [base-tool]
 *   hidden: false
 *   enabled: true
 *   agents: [coordinator, planner]
 * ---
 * # 技能正文 Markdown 内容
 * </pre>
 * <p>
 * 降级兼容策略（4 层）：
 * <ol>
 *   <li>yamlData 有 metadata 键且值是 Map → 从 metadata 内提取全部扩展字段</li>
 *   <li>无 metadata 键 → 从顶层降级读取 hidden/agents/category（向后兼容旧格式）</li>
 *   <li>metadata 存在时，顶层 hidden/agents/category 不读取（metadata 内优先）</li>
 *   <li>所有缺失字段用 SkillMetadata 默认值填充</li>
 * </ol>
 * <p>
 * Spring Bean（@Component），被 SkillScanner 注入使用。
 */
@Component
public class SkillFileParser {

    private static final Logger log = LoggerFactory.getLogger(SkillFileParser.class);
    /** SnakeYAML 解析器实例 — 线程安全，可复用 */
    private final Yaml yaml = new Yaml();

    /**
     * 从文件路径加载技能 — 读取文件内容，解析 frontmatter，构建 SkillInfo。
     * <p>
     * 名称推断规则：
     * - SKILL.md → 取父目录名作为技能名称
     * - xxx.skill.md → 取文件名去掉后缀作为技能名称
     * <p>
     * 名称一致性检查：如果 frontmatter 声明了 name，必须与文件路径推断的名称一致，
     * 否则抛出 NameMismatchError。
     *
     * @param file     SKILL.md 文件的绝对路径
     * @param bundleId 所属 bundle 标识或来源标识
     * @return 解析后的 SkillInfo
     * @throws SkillErrors.InvalidError     文件无法读取或缺少名称
     * @throws SkillErrors.NameMismatchError frontmatter name 与文件路径推断名不一致
     */
    public SkillInfo loadSkillFile(Path file, String bundleId) {
        // 1. 读取文件原始内容
        String raw;
        try {
            raw = Files.readString(file);
        } catch (Exception e) {
            throw new SkillErrors.InvalidError(file.toString(), "无法读取文件: " + e.getMessage());
        }

        // 2. 解析 YAML frontmatter（--- 分隔的部分）
        FrontmatterResult fm = parseFrontmatter(raw);

        // 3. 从文件路径推断名称（仅调用一次）
        String inferred = inferNameFromFile(file);
        String name = fm.name != null ? fm.name : inferred;
        if (name == null || name.isEmpty()) {
            throw new SkillErrors.InvalidError(file.toString(), "技能名称在 frontmatter 或文件路径中缺失");
        }

        // 4. 名称一致性校验：frontmatter name 必须与文件路径推断的名称匹配
        if (fm.name != null && !fm.name.equals(inferred)) {
            throw new SkillErrors.NameMismatchError(file.toString(), inferred, fm.name);
        }

        // 5. 描述降级：frontmatter description 优先，否则从正文首行/首标题提取
        String description = fm.description != null
                ? fm.description
                : extractDescriptionFallback(fm.bodyContent);

        // 6. 正文内容：去掉 frontmatter 后的 Markdown 部分
        String content = fm.bodyContent != null ? fm.bodyContent.trim() : raw.trim();

        // 7. 构建 SkillInfo（含 SkillMetadata）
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
     * 解析 frontmatter — 提取 YAML 头部（--- 包围的部分）并解析为基础字段 + SkillMetadata。
     * <p>
     * 三种边界情况处理：
     * - 文件不以 "---" 开头 → 整文件作为正文，返回全默认 metadata
     * - 找不到结束的 "---" → 整文件作为正文，返回全默认 metadata
     * - YAML 解析异常 → 记录 warn 日志，返回全默认 metadata（不中断流程）
     *
     * @param raw 文件原始内容
     * @return 解析结果（name/description/bodyContent/metadata）
     */
    public FrontmatterResult parseFrontmatter(String raw) {
        FrontmatterResult result = new FrontmatterResult();

        // 边界情况 1：文件不以 "---" 开头 → 无 frontmatter
        if (!raw.startsWith("---")) {
            result.bodyContent = raw;
            result.metadata = SkillMetadata.builder().build();
            return result;
        }

        // 查找结束标记 "---"（从第 3 个字符开始搜索，跳过开头的 "---"）
        int end = raw.indexOf("---", 3);
        // 边界情况 2：找不到结束标记 → 无有效 frontmatter
        if (end < 0) {
            result.bodyContent = raw;
            result.metadata = SkillMetadata.builder().build();
            return result;
        }

        // 提取 YAML 字符串（去掉前后 "---"）和正文内容
        String yamlStr = raw.substring(3, end).trim();
        result.bodyContent = raw.substring(end + 3).trim();

        try {
            // 使用 SnakeYAML 解析 YAML 为 Map
            Map<String, Object> data = yaml.load(yamlStr);
            if (data == null) {
                // YAML 内容为空（只有空行或注释）
                result.metadata = SkillMetadata.builder().build();
                return result;
            }

            // 提取顶层基础字段
            result.name = getString(data, "name");
            result.description = getString(data, "description");

            // 解析 metadata 扩展字段（核心降级逻辑）
            result.metadata = parseMetadata(data);

        } catch (Exception e) {
            // 边界情况 3：YAML 解析失败 → 降级为默认 metadata，不中断加载
            log.warn("YAML frontmatter 解析失败: {}", e.getMessage());
            result.metadata = SkillMetadata.builder().build();
        }

        return result;
    }

    /**
     * 从 yamlData 解析 metadata — 实现降级兼容策略的核心方法。
     * <p>
     * 逻辑分支：
     * - data 中有 "metadata" 键且值是 Map → 从 metadata Map 内提取全部 13 个扩展字段
     * - data 中无 "metadata" 键或值不是 Map → 从顶层 data 降级读取 hidden/agents/category
     *   （向后兼容不使用 metadata 键的旧版 SKILL.md 格式）
     *
     * @param data YAML 解析后的顶层 Map
     * @return 解析后的 SkillMetadata（所有缺失字段使用默认值）
     */
    @SuppressWarnings("unchecked")
    private SkillMetadata parseMetadata(Map<String, Object> data) {
        Object metaObj = data.get("metadata");
        Map<String, Object> metaMap = null;

        // 判断 metadata 键是否存在且值为 Map 类型
        if (metaObj instanceof Map) {
            metaMap = (Map<String, Object>) metaObj;
        }

        SkillMetadata.Builder builder = SkillMetadata.builder();

        if (metaMap != null) {
            // === 路径 A：从 metadata Map 内提取全部扩展字段 ===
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
            builder.enabled(getBoolean(metaMap, "enabled", true));
            builder.agents(getList(metaMap, "agents"));
            builder.version(getString(metaMap, "version"));
            builder.systemPrompt(getString(metaMap, "system_prompt"));
        } else {
            // === 路径 B：无 metadata 键 → 从顶层降级读取（兼容旧格式） ===
            // 旧格式只支持 category/hidden/agents 三个扩展字段在顶层
            builder.category(getString(data, "category"));
            builder.hidden(getBoolean(data, "hidden"));
            builder.enabled(getBoolean(data, "enabled", true));
            builder.agents(getList(data, "agents"));
            // 其余扩展字段（trigger/tags/priority/model 等）在旧格式中不存在，使用默认值
        }

        return builder.build();
    }

    /**
     * 从文件路径推断技能名称。
     * - SKILL.md → 取父目录名（如 skills/my-skill/SKILL.md → "my-skill"）
     * - xxx.skill.md → 取文件名去掉 .skill.md 后缀（如 browser.skill.md → "browser"）
     * - 其他 .md → 去掉 .md 后缀
     *
     * @param file SKILL.md 文件路径
     * @return 推断的技能名称；根目录下的 SKILL.md 返回 null
     */
    public String inferNameFromFile(Path file) {
        String fileName = file.getFileName().toString();
        if ("SKILL.md".equals(fileName)) {
            Path parent = file.getParent();
            if (parent != null && "package".equals(parent.getFileName().toString())) {
                Path skillIdDir = parent.getParent();
                if (skillIdDir != null) {
                    return skillIdDir.getFileName().toString();
                }
            }
            return parent != null ? parent.getFileName().toString() : null;
        }
        return fileName.replace(".skill.md", "").replace(".md", "");
    }

    /**
     * 描述降级提取 — 当 frontmatter 无 description 字段时，从正文提取。
     * 规则：取正文第一个非空行，如果是 Markdown 标题（# 开头）则去掉 # 号，否则直接返回该行。
     *
     * @param content 正文内容（去掉 frontmatter 后的 Markdown）
     * @return 提取的描述文本；正文为空时返回空字符串
     */
    public String extractDescriptionFallback(String content) {
        if (content == null) return "";
        for (String line : content.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            // 如果是标题行（如 "# 技能描述"），去掉 # 前缀
            if (trimmed.startsWith("#")) return trimmed.replaceFirst("^#+\\s*", "");
            // 否则取首行非空文本
            return trimmed;
        }
        return "";
    }

    // --- YAML 值提取辅助方法 ---

    /** 从 Map 中提取 String 值，null 安全 */
    private static String getString(Map<String, Object> data, String key) {
        Object v = data.get(key);
        return v != null ? v.toString() : null;
    }

    /** 从 Map 中提取 boolean 值，支持 Boolean 和 String "true"/"false"，默认 false */
    private static boolean getBoolean(Map<String, Object> data, String key) {
        return getBoolean(data, key, false);
    }

    /** 从 Map 中提取 boolean 值，支持 Boolean 和 String "true"/"false"，缺失时返回 defaultVal */
    private static boolean getBoolean(Map<String, Object> data, String key, boolean defaultVal) {
        Object v = data.get(key);
        if (v == null) return defaultVal;
        if (v instanceof Boolean) return (Boolean) v;
        return "true".equalsIgnoreCase(v.toString());
    }

    /** 从 Map 中提取 int 值，支持 Number 和 String 解析，解析失败返回默认值 */
    private static int getInt(Map<String, Object> data, String key, int defaultVal) {
        Object v = data.get(key);
        if (v == null) return defaultVal;
        if (v instanceof Number) return ((Number) v).intValue();
        try { return Integer.parseInt(v.toString()); } catch (NumberFormatException e) { return defaultVal; }
    }

    /** 从 Map 中提取 List<String> 值，非 List 类型返回空列表 */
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
     * Frontmatter 解析结果 — 承载 parseFrontmatter() 的中间结果。
     * 包含顶层基础字段（name/description）、正文内容和解析后的 SkillMetadata。
     * <p>
     * 字段为 package-private，仅供 SkillFileParser 内部方法访问。
     */
    public static class FrontmatterResult {
        /** 技能名称（来自 frontmatter name 字段），可能为 null */
        String name;
        /** 技能描述（来自 frontmatter description 字段），可能为 null */
        String description;
        /** 去掉 frontmatter 后的 Markdown 正文 */
        String bodyContent;
        /** 解析后的扩展元数据，永不为 null */
        SkillMetadata metadata;

        // --- Getter ---
        public String getName() { return name; }
        public String getDescription() { return description; }
        public String getBodyContent() { return bodyContent; }
        public SkillMetadata getMetadata() { return metadata; }
    }
}