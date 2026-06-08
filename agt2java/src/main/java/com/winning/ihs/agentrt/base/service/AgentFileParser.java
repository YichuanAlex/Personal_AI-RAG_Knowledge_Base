package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.core.agents.*;
import org.yaml.snakeyaml.Yaml;

import java.util.*;

/**
    * Agent 文件解析器 — 解析 agent .md 文件的 YAML frontmatter 为 AgentInfo
 */
public class AgentFileParser {

    /**
        * 将 agent .md 文件内容解析为 AgentInfo 对象
        * 支持带 YAML frontmatter（---包围）的 .md 文件，提取 description、model、tools 等策略字段
        * 无 frontmatter 时直接将整个内容作为 prompt
        * @param name agent 名称（从文件名推导）
        * @param content 原始文件内容
        * @return 解析后的 AgentInfo，包含 prompt 正文
     */
    public AgentInfo parseAgentMd(String name, String content) {
        AgentInfo info = AgentInfo.builder()
                .name(name)
                .mode("primary")
                .native_(false)
                .build();

        // 检测 YAML frontmatter（以 "---" 开头）
        if (content.startsWith("---")) {
            // 找到 frontmatter 结束标记，提取 YAML 区域和 prompt 正文
            int end = content.indexOf("---", 3);
            if (end > 0) {
                String frontmatter = content.substring(3, end).trim();
                String promptBody = content.substring(end + 3).trim();

                // 使用 SnakeYAML 解析 frontmatter
                try {
                    Yaml yaml = new Yaml();
                    Map<String, Object> fm = yaml.load(frontmatter);
                    if (fm != null) {
                        // 解析字符串字段：description、display_name、mode 等
                        // String fields
                        if (fm.get("description") instanceof String d) info.setDescription(d);
                        if (fm.get("display_name") instanceof String dn) info.setDisplayName(dn);
                        if (fm.get("name") instanceof String n && !n.isBlank()) info.setName(n.trim());
                        if (fm.get("mode") instanceof String m) info.setMode(m);
                        if (fm.get("variant") instanceof String v) info.setVariant(v);
                        if (fm.get("color") instanceof String c) info.setColor(c);
                        // 解析 model 字段：格式为 "providerID/modelID"
                        if (fm.get("model") instanceof String modelStr) {
                            String[] parts = modelStr.split("/");
                            if (parts.length == 2) {
                                info.setModel(ModelConfig.builder()
                                        .providerID(parts[0])
                                        .modelID(parts[1])
                                        .build());
                            }
                        }

                        // 解析数值字段：steps、temperature、topP
                        // Integer fields
                        if (fm.get("steps") instanceof Integer s) info.setSteps(s);
                        if (fm.get("temperature") instanceof Number t) info.setTemperature(t.doubleValue());
                        if (fm.get("topP") instanceof Number tp) info.setTopP(tp.doubleValue());

                        // tools policy
                        if (fm.get("tools") instanceof Map toolsMap) {
                            ToolsPolicy toolsPolicy = ToolsPolicy.builder().build();
                            if (toolsMap.get("allow") instanceof List allowList) {
                                toolsPolicy.setAllow(allowList.stream().map(Object::toString).toList());
                            }
                            if (toolsMap.get("deny") instanceof List denyList) {
                                toolsPolicy.setDeny(denyList.stream().map(Object::toString).toList());
                            }
                            if (toolsMap.get("ask") instanceof List askList) {
                                toolsPolicy.setAsk(askList.stream().map(Object::toString).toList());
                            }
                            info.setTools(toolsPolicy);
                        }

                        // mcp policy
                        if (fm.get("mcp") instanceof Map mcpMap) {
                            McpPolicy mcpPolicy = McpPolicy.builder().build();
                            if (mcpMap.get("allow") instanceof Map allowMap) {
                                Map<String, List<String>> parsed = new LinkedHashMap<>();
                                for (var entry : ((Map<String, Object>) allowMap).entrySet()) {
                                    if (entry.getValue() instanceof List list) {
                                        parsed.put(entry.getKey(), list.stream().map(Object::toString).toList());
                                    }
                                }
                                mcpPolicy.setAllow(parsed);
                            }
                            if (mcpMap.get("deny") instanceof Map denyMap) {
                                Map<String, List<String>> parsed = new LinkedHashMap<>();
                                for (var entry : ((Map<String, Object>) denyMap).entrySet()) {
                                    if (entry.getValue() instanceof List list) {
                                        parsed.put(entry.getKey(), list.stream().map(Object::toString).toList());
                                    }
                                }
                                mcpPolicy.setDeny(parsed);
                            }
                            if (mcpMap.get("ask") instanceof Map askMap) {
                                Map<String, List<String>> parsed = new LinkedHashMap<>();
                                for (var entry : ((Map<String, Object>) askMap).entrySet()) {
                                    if (entry.getValue() instanceof List list) {
                                        parsed.put(entry.getKey(), list.stream().map(Object::toString).toList());
                                    }
                                }
                                mcpPolicy.setAsk(parsed);
                            }
                            info.setMcp(mcpPolicy);
                        }

                        // skills policy
                        if (fm.get("skills") instanceof Map skillsMap) {
                            SkillsPolicy skillsPolicy = SkillsPolicy.builder().build();
                            if (skillsMap.get("allow") instanceof List allowList) {
                                skillsPolicy.setAllow(allowList.stream().map(Object::toString).toList());
                            }
                            if (skillsMap.get("deny") instanceof List denyList) {
                                skillsPolicy.setDeny(denyList.stream().map(Object::toString).toList());
                            }
                            if (skillsMap.get("ask") instanceof List askList) {
                                skillsPolicy.setAsk(askList.stream().map(Object::toString).toList());
                            }
                            info.setSkills(skillsPolicy);
                        }

                        // a2ui policy
                        if (fm.get("a2ui") instanceof Map a2uiMap) {
                            A2uiPolicy a2uiPolicy = A2uiPolicy.builder().build();
                            if (a2uiMap.get("allow") instanceof List allowList) {
                                a2uiPolicy.setAllow(allowList.stream().map(Object::toString).toList());
                            }
                            if (a2uiMap.get("deny") instanceof List denyList) {
                                a2uiPolicy.setDeny(denyList.stream().map(Object::toString).toList());
                            }
                            if (a2uiMap.get("ask") instanceof List askList) {
                                a2uiPolicy.setAsk(askList.stream().map(Object::toString).toList());
                            }
                            info.setA2ui(a2uiPolicy);
                        }
                    }
                // YAML 解析失败时回退到逐行解析 description/display_name
                    } catch (Exception e) {
                    // Fallback: simple line parsing for description/display_name
                    for (String line : frontmatter.split("\n")) {
                        if (line.startsWith("description:")) {
                            info.setDescription(line.substring("description:".length()).trim());
                        } else if (line.startsWith("display_name:")) {
                            info.setDisplayName(line.substring("display_name:".length()).trim());
                        }
                    }
                }

                // 设置 prompt 正文
                info.setPrompt(promptBody);
            }
        // 无 frontmatter，整个内容作为 prompt
        } else {
            info.setPrompt(content);
        }

        // 如果 description 为空，设置默认描述
        if (info.getDescription() == null) info.setDescription(name + " agent");
        return info;
    }
}