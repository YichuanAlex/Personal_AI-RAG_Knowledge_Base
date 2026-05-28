package com.winning.ihs.agentrt.core.skills;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 技能格式化器 — 提供四种格式化模式和代理过滤功能。
 * <ul>
 *   <li>{@link #fmtVerbose} — XML 详细格式，包含全部元数据字段，用于系统提示注入</li>
 *   <li>{@link #fmtBrief} — Markdown 列表格式，仅 name + description，用于简洁展示</li>
 *   <li>{@link #fmtByCategory} — XML 分类分组格式，按 category 分组展示</li>
 *   <li>{@link #fmtSearchResult} — XML 搜索结果格式，包含 relevance-score 评分</li>
 *   <li>{@link #filterByAgent} — 按代理过滤技能列表（隐藏 + agents 白名单）</li>
 * </ul>
 * <p>
 * 所有 XML 输出均通过 {@link #esc} 方法进行 HTML 实体转义，防止注入。
 */
public class SkillFmt {

    /**
     * XML 详细格式 — 输出技能的完整元数据信息。
     * 包含字段：name、description、location、category、trigger、tags、
     * recommended_model、model_fallback、model_capability、requires_mcp、requires_skill。
     * 仅输出非空字段，空字段跳过。
     * <p>
     * 用途：注入到 LLM 系统提示的 available_skills 区块。
     *
     * @param skills 技能列表
     * @return XML 格式字符串；空列表时返回提示文本
     */
    public static String fmtVerbose(List<SkillInfo> skills) {
        if (skills.isEmpty()) return "No skills are currently available.";

        StringBuilder sb = new StringBuilder();
        sb.append("<available_skills>\n");
        for (SkillInfo skill : skills) {
            sb.append("  <skill>\n");
            // 基础字段
            sb.append("    <name>").append(esc(skill.getName())).append("</name>\n");
            sb.append("    <description>").append(esc(skill.getDescription())).append("</description>\n");
            if (skill.getDirectory() != null) {
                sb.append("    <location>").append(esc(skill.getDirectory())).append("</location>\n");
            }
            if (skill.getCategory() != null) {
                sb.append("    <category>").append(esc(skill.getCategory())).append("</category>\n");
            }
            if (skill.getTrigger() != null) {
                sb.append("    <trigger>").append(esc(skill.getTrigger())).append("</trigger>\n");
            }
            if (!skill.getMetadata().getTags().isEmpty()) {
                sb.append("    <tags>").append(esc(joinTags(skill))).append("</tags>\n");
            }
            // 模型相关字段
            SkillMetadata meta = skill.getMetadata();
            if (meta.getModel() != null) {
                sb.append("    <recommended_model>").append(esc(meta.getModel())).append("</recommended_model>\n");
            }
            if (meta.getModelFallback() != null) {
                sb.append("    <model_fallback>").append(esc(meta.getModelFallback())).append("</model_fallback>\n");
            }
            if (!meta.getModelCapability().isEmpty()) {
                sb.append("    <model_capability>").append(esc(joinList(meta.getModelCapability()))).append("</model_capability>\n");
            }
            // 依赖字段
            if (!meta.getRequiresMcp().isEmpty()) {
                sb.append("    <requires_mcp>").append(esc(joinList(meta.getRequiresMcp()))).append("</requires_mcp>\n");
            }
            if (!meta.getRequiresSkill().isEmpty()) {
                sb.append("    <requires_skill>").append(esc(joinList(meta.getRequiresSkill()))).append("</requires_skill>\n");
            }
            sb.append("  </skill>\n");
        }
        sb.append("</available_skills>");
        return sb.toString();
    }

    /**
     * Markdown 列表格式 — 简洁的 name + description 列表。
     * <p>
     * 用途：CLI 或非 XML 场景下的技能列表展示。
     *
     * @param skills 技能列表
     * @return Markdown 格式字符串
     */
    public static String fmtBrief(List<SkillInfo> skills) {
        if (skills.isEmpty()) return "No skills are currently available.";

        StringBuilder sb = new StringBuilder();
        sb.append("## Available Skills\n");
        for (SkillInfo skill : skills) {
            sb.append("- **").append(esc(skill.getName())).append("**: ")
                    .append(esc(skill.getDescription())).append("\n");
        }
        return sb.toString();
    }

    /**
     * XML 分类分组格式 — 按 category 字段分组，无分类的技能归入 "uncategorized"。
     * <p>
     * 输出格式示例：
     * <pre>
     * &lt;available_skills&gt;
     *   &lt;category name="clinical"&gt;
     *     &lt;skill name="mdt-admission" description="..." /&gt;
     *   &lt;/category&gt;
     * &lt;/available_skills&gt;
     * </pre>
     *
     * @param skills 技能列表
     * @return 按分类分组的 XML 字符串
     */
    public static String fmtByCategory(List<SkillInfo> skills) {
        if (skills.isEmpty()) return "No skills are currently available.";

        // 按 category 分组，null category 归入 "uncategorized"
        Map<String, List<SkillInfo>> grouped = groupByCategory(skills);

        StringBuilder sb = new StringBuilder();
        sb.append("<available_skills>\n");
        for (Map.Entry<String, List<SkillInfo>> entry : grouped.entrySet()) {
            sb.append("  <category name=\"").append(esc(entry.getKey())).append("\">\n");
            for (SkillInfo skill : entry.getValue()) {
                // 自闭合标签，属性形式输出 name 和 description
                sb.append("    <skill name=\"").append(esc(skill.getName()))
                        .append("\" description=\"").append(esc(skill.getDescription()))
                        .append("\" />\n");
            }
            sb.append("  </category>\n");
        }
        sb.append("</available_skills>");
        return sb.toString();
    }

    /**
     * XML 搜索结果格式 — 输出匹配技能及其相关性评分。
     * <p>
     * 每个技能输出为自闭合 XML 标签，属性包含 name/description/category/tags/trigger/relevance-score。
     *
     * @param skills 匹配的技能列表（已按评分排序）
     * @param scores 技能名称 → 评分的映射
     * @return 搜索结果 XML 字符串
     */
    public static String fmtSearchResult(List<SkillInfo> skills, Map<String, Double> scores) {
        if (skills.isEmpty()) return "No matching skills found.";

        StringBuilder sb = new StringBuilder();
        sb.append("<skill_search_results>\n");
        for (SkillInfo skill : skills) {
            Double score = scores.getOrDefault(skill.getName(), 0.0);
            sb.append("  <skill name=\"").append(esc(skill.getName()))
                    .append("\" description=\"").append(esc(skill.getDescription()))
                    .append("\" category=\"").append(esc(skill.getCategory() != null ? skill.getCategory() : ""))
                    .append("\" tags=\"").append(esc(joinTags(skill)))
                    .append("\" trigger=\"").append(esc(skill.getTrigger() != null ? skill.getTrigger() : ""))
                    // 评分保留两位小数
                    .append("\" relevance-score=\"").append(String.format("%.2f", score))
                    .append("\" />\n");
        }
        sb.append("</skill_search_results>");
        return sb.toString();
    }

    /**
     * 按代理过滤 — 两层过滤逻辑：
     * <ol>
     *   <li>移除 hidden=true 的技能（隐藏技能不在系统提示中展示）</li>
     *   <li>保留 agents 为空（所有代理可用）或 agents 包含指定代理名的技能</li>
     * </ol>
     * 过滤后按名称字母排序，确保输出稳定。
     *
     * @param skills    待过滤的技能列表
     * @param agentName 当前代理名称
     * @return 过滤并排序后的技能列表
     */
    public static List<SkillInfo> filterByAgent(List<SkillInfo> skills, String agentName) {
        return skills.stream()
                // 过滤 1：排除隐藏技能
                .filter(s -> !s.isHidden())
                // 过滤 2：agents 为空（所有代理可用）或包含当前代理名
                .filter(s -> s.getMetadata().getAgents().isEmpty()
                        || s.getMetadata().getAgents().contains(agentName))
                // 按名称字母排序确保输出稳定
                .sorted((a, b) -> a.getName().compareTo(b.getName()))
                .collect(Collectors.toList());
    }

    // --- 辅助方法 ---

    /**
     * 按 category 分组 — null category 归入 "uncategorized"。
     * 使用 LinkedHashMap 保持插入顺序（首次出现的 category 排前面）。
     */
    private static Map<String, List<SkillInfo>> groupByCategory(List<SkillInfo> skills) {
        Map<String, List<SkillInfo>> grouped = new LinkedHashMap<>();
        for (SkillInfo skill : skills) {
            String cat = skill.getCategory() != null ? skill.getCategory() : "uncategorized";
            grouped.computeIfAbsent(cat, k -> new ArrayList<>()).add(skill);
        }
        return grouped;
    }

    /** 将技能的 tags 列表拼接为逗号分隔字符串 */
    private static String joinTags(SkillInfo skill) {
        return skill.getMetadata().getTags().stream().collect(Collectors.joining(", "));
    }

    /** 将字符串列表拼接为逗号分隔字符串 */
    private static String joinList(List<String> list) {
        return list.stream().collect(Collectors.joining(", "));
    }

    /**
     * XML 特殊字符转义 — 防止技能内容中的特殊字符破坏 XML 结构。
     * 转义 &、<、>、" 四个字符。
     */
    private static String esc(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}