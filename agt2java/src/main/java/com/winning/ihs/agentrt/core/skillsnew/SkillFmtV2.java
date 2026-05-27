package com.winning.ihs.agentrt.core.skillsnew;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 技能格式化器 V2 — 提供四种格式化模式 + 代理过滤。
 * - fmtVerbose: XML 详细格式，用于系统提示注入
 * - fmtBrief: Markdown 列表格式
 * - fmtByCategory: XML 分类分组格式（新增）
 * - fmtSearchResult: XML 搜索结果格式（新增）
 * - filterByAgent: 按代理过滤技能列表
 */
public class SkillFmtV2 {

    /**
     * XML 详细格式 — 包含 name/description/location/category/trigger/tags。
     */
    public static String fmtVerbose(List<SkillInfoV2> skills) {
        if (skills.isEmpty()) return "No skills are currently available.";

        StringBuilder sb = new StringBuilder();
        sb.append("<available_skills>\n");
        for (SkillInfoV2 skill : skills) {
            sb.append("  <skill>\n");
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
            sb.append("  </skill>\n");
        }
        sb.append("</available_skills>");
        return sb.toString();
    }

    /**
     * Markdown 列表格式 — name + description。
     */
    public static String fmtBrief(List<SkillInfoV2> skills) {
        if (skills.isEmpty()) return "No skills are currently available.";

        StringBuilder sb = new StringBuilder();
        sb.append("## Available Skills\n");
        for (SkillInfoV2 skill : skills) {
            sb.append("- **").append(esc(skill.getName())).append("**: ")
                    .append(esc(skill.getDescription())).append("\n");
        }
        return sb.toString();
    }

    /**
     * XML 分类分组格式 — 按 category 分组，无分类放入 "uncategorized"。
     */
    public static String fmtByCategory(List<SkillInfoV2> skills) {
        if (skills.isEmpty()) return "No skills are currently available.";

        Map<String, List<SkillInfoV2>> grouped = groupByCategory(skills);

        StringBuilder sb = new StringBuilder();
        sb.append("<available_skills>\n");
        for (Map.Entry<String, List<SkillInfoV2>> entry : grouped.entrySet()) {
            sb.append("  <category name=\"").append(esc(entry.getKey())).append("\">\n");
            for (SkillInfoV2 skill : entry.getValue()) {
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
     * XML 搜索结果格式 — 包含 name/description/category/tags/trigger/relevance-score。
     */
    public static String fmtSearchResult(List<SkillInfoV2> skills, Map<String, Double> scores) {
        if (skills.isEmpty()) return "No matching skills found.";

        StringBuilder sb = new StringBuilder();
        sb.append("<skill_search_results>\n");
        for (SkillInfoV2 skill : skills) {
            Double score = scores.getOrDefault(skill.getName(), 0.0);
            sb.append("  <skill name=\"").append(esc(skill.getName()))
                    .append("\" description=\"").append(esc(skill.getDescription()))
                    .append("\" category=\"").append(esc(skill.getCategory() != null ? skill.getCategory() : ""))
                    .append("\" tags=\"").append(esc(joinTags(skill)))
                    .append("\" trigger=\"").append(esc(skill.getTrigger() != null ? skill.getTrigger() : ""))
                    .append("\" relevance-score=\"").append(String.format("%.2f", score))
                    .append("\" />\n");
        }
        sb.append("</skill_search_results>");
        return sb.toString();
    }

    /**
     * 按代理过滤 — 移除隐藏技能，只保留 agents 列表包含指定代理或 agents 为空的技能。
     * 不依赖 AgentInfo（策略层），仅按 metadata.agents 过滤。
     */
    public static List<SkillInfoV2> filterByAgent(List<SkillInfoV2> skills, String agentName) {
        return skills.stream()
                .filter(s -> !s.isHidden())
                .filter(s -> s.getMetadata().getAgents().isEmpty()
                        || s.getMetadata().getAgents().contains(agentName))
                .sorted((a, b) -> a.getName().compareTo(b.getName()))
                .collect(Collectors.toList());
    }

    // --- 辅助方法 ---
    private static Map<String, List<SkillInfoV2>> groupByCategory(List<SkillInfoV2> skills) {
        Map<String, List<SkillInfoV2>> grouped = new LinkedHashMap<>();
        for (SkillInfoV2 skill : skills) {
            String cat = skill.getCategory() != null ? skill.getCategory() : "uncategorized";
            grouped.computeIfAbsent(cat, k -> new ArrayList<>()).add(skill);
        }
        return grouped;
    }

    private static String joinTags(SkillInfoV2 skill) {
        return skill.getMetadata().getTags().stream().collect(Collectors.joining(", "));
    }

    private static String esc(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}