package com.winning.ihs.agentrt.chat.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.tools.mem.MemoryToolSupport;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Agent Prompt 模板 — 从 .md 文件加载并解析为系统/用户/助手部分。
 * 支持 YAML frontmatter 解析（mode、enabledTools 等配置项）。
 */
public class PromptTemplate {
    private static final Logger log = LoggerFactory.getLogger(PromptTemplate.class); // 日志器

    private String agentName; // Agent 名称
    private String systemPrompt; // 系统提示内容
    private String userPromptTemplate; // 用户提示模板
    private List<String> enabledTools; // 启用的工具名称列表
    private String mode; // 运行模式："primary" 或 "subagent"

    /** 创建默认的 ask 模板 */
    public static PromptTemplate defaultAsk() {
        PromptTemplate template = new PromptTemplate();
        template.agentName = "ask";
        template.mode = "primary";
        template.systemPrompt = """
                You are a helpful AI assistant. You help users with their questions and tasks.
                You have access to various tools to help accomplish tasks.
                Always think step-by-step and provide clear, actionable responses.
                """;
        template.enabledTools = defaultAskEnabledTools();
        return template;
    }

    private static List<String> defaultAskEnabledTools() {
        List<String> tools = new ArrayList<>(List.of(
                "bash", "read", "write", "edit", "glob", "grep", "list",
                "webfetch", "websearch"));
        if (MemoryToolSupport.isEnabled()) {
            tools.addAll(List.of("memory_get", "memory_append", "memory_write", "memory_search"));
        }
        return tools;
    }

    /** 从内容字符串创建模板 — 支持解析 YAML frontmatter */
    public static PromptTemplate fromContent(String name, String content) {
        PromptTemplate template = new PromptTemplate();
        template.agentName = name;

        // Parse frontmatter
        if (content.startsWith("---")) {
            int end = content.indexOf("---", 3);
            if (end > 0) {
                String frontmatter = content.substring(3, end).trim();
                parseFrontmatter(template, frontmatter);
                content = content.substring(end + 3).trim();
            }
        }

        template.systemPrompt = content;
        return template;
    }

    /** 解析 YAML frontmatter — 使用 SnakeYAML 解析嵌套结构（如 tools: {allow: [...], deny: [...]}） */
    private static void parseFrontmatter(PromptTemplate template, String frontmatter) {
        // Use SnakeYAML for nested YAML structures (e.g., tools: {allow: [...], deny: [...]})
        try {
            org.yaml.snakeyaml.Yaml yaml = new org.yaml.snakeyaml.Yaml();
            Map<String, Object> fm = yaml.load(frontmatter);
            if (fm == null) return;

            if (fm.get("mode") instanceof String m) template.mode = m;

            if (fm.get("tools") instanceof Map toolsMap) {
                Object allow = toolsMap.get("allow");
                if (allow instanceof List allowList) {
                    template.enabledTools = allowList.stream()
                            .map(Object::toString)
                            .toList();
                }
            } else if (fm.get("tools") instanceof String toolsStr) {
                template.enabledTools = List.of(toolsStr.split(","));
            }
        } catch (Exception e) {
            // Fallback to line-by-line parsing for simple frontmatter
            log.warn("YAML parse failed for frontmatter, falling back to line parsing: {}", e.getMessage());
            for (String line : frontmatter.split("\n")) {
                String[] parts = line.split(":", 2);
                if (parts.length == 2) {
                    String key = parts[0].trim();
                    String value = parts[1].trim();
                    if ("mode".equals(key)) template.mode = value;
                    if ("tools".equals(key)) template.enabledTools = List.of(value.split(","));
                }
            }
        }
    }

    public String getAgentName() { return agentName; }
    public void setAgentName(String agentName) { this.agentName = agentName; }
    public String getSystemPrompt() { return systemPrompt; }
    public void setSystemPrompt(String systemPrompt) { this.systemPrompt = systemPrompt; }
    public String getUserPromptTemplate() { return userPromptTemplate; }
    public void setUserPromptTemplate(String userPromptTemplate) { this.userPromptTemplate = userPromptTemplate; }
    public List<String> getEnabledTools() { return enabledTools; }
    public void setEnabledTools(List<String> enabledTools) { this.enabledTools = enabledTools; }
    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }
}