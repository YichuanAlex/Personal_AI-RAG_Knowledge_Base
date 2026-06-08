package com.winning.ihs.agentrt.tools.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.skills.SkillService;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillFmt;
import com.winning.ihs.agentrt.core.skills.SkillMDInjector;
import com.winning.ihs.agentrt.core.skills.DependSkillChecker;
import com.winning.ihs.agentrt.core.skills.DependCheckResult;
import org.springframework.ai.tool.annotation.ToolParam;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
    * Skill tool — 动态列出可用技能、检查权限、返回 skill_content
    * 已切换为 SkillInfo + SkillFmt
 */
public class SkillTool {

    public SkillTool() { INSTANCE = this; }
    public static volatile SkillTool INSTANCE;
    private static final Logger log =
            LoggerFactory.getLogger(SkillTool.class);

    public static final String TOOL_ID = "skill";

    private static final String PROMPT_EN =
            "Load a specialized skill when the task at hand matches one of the skills listed in the system prompt.\n\n"
            + "Use this tool to inject the skill's instructions and resources into current conversation. "
            + "The output may contain detailed workflow guidance as well as references to scripts, files, etc in the same directory as the skill.\n\n"
            + "The skill name must match one of the skills listed in your system prompt.";

    private static final String PROMPT_ZH =
            "当任务匹配系统提示中列出的某个技能时，加载该专业技能。\n\n"
            + "使用此工具将技能的指令和资源注入当前对话。输出可能包含详细的工作流指引，以及技能目录中的脚本、文件等参考资源。\n\n"
            + "技能名称必须与系统提示中列出的可用技能之一匹配。";

    /** 根据语言配置返回提示词 — mirrors BashTool.prompt() pattern */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    @Tool(name = "skill", description = "Load a specialized skill that provides domain-specific instructions and workflows. Use this tool to load a skill when a task matches one of the available skills listed in <available_skills> in the system prompt.")
    public Map<String, Object> execute(
            @ToolParam(description = "The name of the skill from available_skills") String name) {
        log.info("=== Tool call: skill === name={}", name);

        if (name == null || name.isBlank()) {
            return Map.of("error", "skill name is required");
        }

        // SkillService may not be loaded (standalone or unit test)
        if (SkillService.INSTANCE == null) {
            return Map.of("error", "Skill service not available", "output", "No skills loaded — SkillService not initialized.");
        }

        // Permission check
        String agentName = ContextHolder.getAgentName();
        AgentInfo agent = AgentService.INSTANCE != null ? AgentService.INSTANCE.getAgent(agentName) : null;
        AgentResourceAllow.Action action = AgentResourceAllow.actionForSkill(agent, name);
        if (action == AgentResourceAllow.Action.DENY) {
            return Map.of(
                    "error", "Skill \"" + name + "\" is denied by policy",
                    "output", "Permission denied for skill: " + name
            );
        }
        if (action == AgentResourceAllow.Action.ASK) {
            log.info("Skill permission ask required for: {} (agent: {})", name, agentName);
        }

        // Resolve skill from SkillService
        SkillInfo info = SkillService.INSTANCE.getSkill(name);

        if (info == null) {
            List<String> available = visibleSkillsForCurrentAgent().stream()
                    .map(SkillInfo::getName)
                    .toList();
            RequestCtx.setSkillReadRoot(null);
            return Map.of(
                    "error", "Skill \"" + name + "\" not found.",
                    "available", available,
                    "output", "Error: Skill \"" + name + "\" not found. Available skills: " + available
            );
        }

        // Build skill_content
        String baseDirectory = info.getDirectory() != null && !info.getDirectory().isEmpty()
                ? info.getDirectory() : "";
        Path dirPath = baseDirectory.isEmpty() ? null : Path.of(baseDirectory);
        if (dirPath != null) {
            RequestCtx.setSkillReadRoot(dirPath.toAbsolutePath().normalize());
        } else {
            RequestCtx.setSkillReadRoot(null);
        }
        String baseUrl = pathToUrl(dirPath);

        StringBuilder content = new StringBuilder();
        content.append("<skill_content name=\"").append(info.getName()).append("\"");
        if (!baseDirectory.isEmpty()) {
            content.append(" base_directory=\"").append(baseDirectory).append("\"");
        }
        content.append(">\n");
        content.append("# Skill: ").append(info.getName()).append("\n\n");
        content.append(info.getContent()).append("\n\n");

        if (!baseDirectory.isEmpty() && dirPath != null) {
            content.append("Base directory for this skill: ").append(baseUrl).append("\n");
            content.append("Relative paths in this skill (e.g., scripts/, reference/) are relative to this base directory.\n");
            content.append("Note: file list is sampled.\n\n");

            // skill_files
            content.append("<skill_files>\n");
            try (var stream = Files.walk(dirPath)) {
                List<String> files = stream
                        .filter(Files::isRegularFile)
                        .filter(p -> !p.getFileName().toString().equals("SKILL.md"))
                        .limit(50)
                        .map(p -> dirPath.relativize(p).toString())
                        .collect(Collectors.toList());
                for (String f : files) {
                    content.append(f).append("\n");
                }
            } catch (Exception e) {
                log.warn("Failed to list skill files: {}", e.getMessage());
            }
            content.append("</skill_files>\n");
        }

        // 技能元数据声明注入（模型推荐、MCP/技能依赖状态）
        String metaXml;
        if (DependSkillChecker.INSTANCE != null) {
            DependCheckResult result = DependSkillChecker.INSTANCE.checkAll(info);
            metaXml = SkillMDInjector.fromCheckResult(result);
        } else {
            // SkillDependencyChecker 不可用时回退到内联检查
            Set<String> connectedMcpNames = SkillService.INSTANCE != null
                    ? SkillService.INSTANCE.getConnectedMcpNames() : Set.of();
            Set<String> availableSkillNames = SkillService.INSTANCE != null
                    ? visibleSkillsForCurrentAgent().stream()
                            .map(SkillInfo::getName).collect(Collectors.toSet()) : Set.of();
            metaXml = SkillMDInjector.metadataSummary(info, connectedMcpNames, availableSkillNames);
        }
        if (!metaXml.isEmpty()) {
            content.append("\n").append(metaXml);
        }

        content.append("</skill_content>");

        return Map.of(
                "title", "Loaded skill: " + info.getName(),
                "output", content.toString(),
                "metadata", Map.of("name", info.getName(), "dir", baseDirectory)
        );
    }

    /** ToolDef.define() — returns ToolDef.Info with JSON Schema for parameters */
    public static ToolInfo define() {
        // Dynamic description with available skills
        StringBuilder desc = new StringBuilder();
        desc.append("Load a specialized skill that provides domain-specific instructions and workflows. ");
        desc.append("Use this tool to load a skill when a task matches one of the available skills listed in <available_skills> in the system prompt. ");

        if (SkillService.INSTANCE != null) {
            List<SkillInfo> filtered = visibleSkillsForCurrentAgent();
            if (!filtered.isEmpty()) {
                desc.append("\n\nCurrently available skills:\n");
                desc.append(SkillFmt.fmtBrief(filtered));
            }
        }

        return ToolDefintion.define(TOOL_ID, desc.toString(),
                """
                {
                  "type": "object",
                  "properties": {
                    "name": {
                      "type": "string",
                      "description": "The name of the skill from available_skills"
                    }
                  },
                  "required": ["name"]
                }
                """);
    }

    private static List<SkillInfo> visibleSkillsForCurrentAgent() {
        if (SkillService.INSTANCE == null) {
            return List.of();
        }
        String agentName = ContextHolder.getAgentName();
        AgentInfo agent = AgentService.INSTANCE != null ? AgentService.INSTANCE.getAgent(agentName) : null;
        return SkillFmt.filterForAgent(SkillService.INSTANCE.listSkills(), agent);
    }

    private static String pathToUrl(Path path) {
        if (path == null) return "";
        try {
            return new URI("file", path.toAbsolutePath().toString(), null).toString();
        } catch (Exception e) {
            return path.toAbsolutePath().toString();
        }
    }
}