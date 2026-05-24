package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 技能格式化器 — 提供两种格式化模式：
 * - verbose: XML <available_skills> 格式，用于系统提示注入
 * - brief: Markdown 列表格式，用于工具描述
 * 以及 filterByAgent() — 按代理策略过滤技能列表。
 */
public class SkillFmt {

    /**
     * XML 格式，用于系统提示注入。
     * 输出格式：<available_skills><skill><name>...</name><description>...</description><location>...</location></skill>...</available_skills>
     */
    public static String fmtVerbose(List<SkillService.SkillInfo> skills) {
        if (skills.isEmpty()) return "No skills are currently available.";

        StringBuilder sb = new StringBuilder();
        sb.append("<available_skills>\n");
        for (SkillService.SkillInfo skill : skills) {
            sb.append("  <skill>\n");
            sb.append("    <name>").append(skill.name).append("</name>\n");
            sb.append("    <description>").append(skill.description).append("</description>\n");
            if (skill.directory != null) {
                sb.append("    <location>").append(pathToUrl(skill.directory)).append("</location>\n");
            }
            sb.append("  </skill>\n");
        }
        sb.append("</available_skills>");
        return sb.toString();
    }

    /**
     * Markdown 格式，用于工具描述。
     * 输出格式：## Available Skills\n  - name: description
     */
    public static String fmtBrief(List<SkillService.SkillInfo> skills) {
        if (skills.isEmpty()) return "No skills are currently available.";

        StringBuilder sb = new StringBuilder();
        sb.append("## Available Skills\n");
        for (SkillService.SkillInfo skill : skills) {
            sb.append("- **").append(skill.name).append("**: ").append(skill.description).append("\n");
        }
        return sb.toString();
    }

    /**
     * 按代理策略过滤技能 — 移除被 DENY 的技能和隐藏技能，按名称排序返回。
     */
    public static List<SkillService.SkillInfo> filterByAgent(List<SkillService.SkillInfo> skills, AgentInfo agent) {
        return skills.stream()
                .filter(s -> {
                    AgentResourceAllow.Action action = AgentResourceAllow.actionForSkill(agent, s.name);
                    return action != AgentResourceAllow.Action.DENY;
                })
                .filter(s -> !s.hidden)
                .sorted((a, b) -> a.name.compareTo(b.name))
                .collect(Collectors.toList());
    }

    private static String pathToUrl(Path path) {
        try {
            return new URI("file", path.toAbsolutePath().toString(), null).toString();
        } catch (Exception e) {
            return path.toAbsolutePath().toString();
        }
    }
}