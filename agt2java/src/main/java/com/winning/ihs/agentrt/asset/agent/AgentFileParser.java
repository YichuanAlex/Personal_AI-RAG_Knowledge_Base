package com.winning.ihs.agentrt.asset.agent;

import com.winning.ihs.agentrt.asset.policy.A2uiPolicy;
import com.winning.ihs.agentrt.asset.policy.AssetPolicyParser;
import com.winning.ihs.agentrt.asset.policy.McpPolicyParser;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;
import org.yaml.snakeyaml.Yaml;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent 文件解析器 — 解析 agent .md 文件的 YAML frontmatter 为 AgentInfo。
 */
public class AgentFileParser {

    /**
     * 将 agent .md 文件内容解析为 AgentInfo 对象。
     * 支持带 YAML frontmatter（---包围）的 .md 文件，提取 description、model、tools 等策略字段。
     * 无 frontmatter 时直接将整个内容作为 prompt。
     */
    public AgentInfo parseAgentMd(String name, String content) {
        AgentInfo info = AgentInfo.builder()
                .name(name)
                .mode("primary")
                .native_(false)
                .build();

        if (content.startsWith("---")) {
            int end = content.indexOf("---", 3);
            if (end > 0) {
                String frontmatter = content.substring(3, end).trim();
                String promptBody = content.substring(end + 3).trim();

                try {
                    Yaml yaml = new Yaml();
                    Map<String, Object> fm = yaml.load(frontmatter);
                    if (fm != null) {
                        if (fm.get("description") instanceof String d) {
                            info.setDescription(d);
                        }
                        if (fm.get("display_name") instanceof String dn) {
                            info.setDisplayName(dn);
                        }
                        if (fm.get("name") instanceof String n && !n.isBlank()) {
                            info.setName(n.trim());
                        }
                        if (fm.get("mode") instanceof String m) {
                            info.setMode(m);
                        }
                        if (fm.get("hidden") instanceof Boolean h) {
                            info.setHidden(h);
                        }
                        if (fm.get("variant") instanceof String v) {
                            info.setVariant(v);
                        }
                        if (fm.get("color") instanceof String c) {
                            info.setColor(c);
                        }
                        if (fm.get("model") instanceof String modelStr) {
                            String[] parts = modelStr.split("/");
                            if (parts.length == 2) {
                                info.setModel(ModelConfig.builder()
                                        .providerID(parts[0])
                                        .modelID(parts[1])
                                        .build());
                            }
                        }

                        if (fm.get("steps") instanceof Integer s) {
                            info.setSteps(s);
                        }
                        if (fm.get("temperature") instanceof Number t) {
                            info.setTemperature(t.doubleValue());
                        }
                        if (fm.get("topP") instanceof Number tp) {
                            info.setTopP(tp.doubleValue());
                        }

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

                        if (fm.get("mcp") instanceof Map mcpMap) {
                            info.setMcp(McpPolicyParser.parse(mcpMap));
                        }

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

                        if (fm.get("rest") instanceof Map<?, ?> restMap) {
                            info.setRest(AssetPolicyParser.parseRest(restMap));
                        }
                        if (fm.get("dbs") instanceof Map<?, ?> dbsMap) {
                            info.setDbs(AssetPolicyParser.parseDbs(dbsMap));
                        }
                        if (fm.get("jobs") instanceof Map<?, ?> jobsMap) {
                            info.setJobs(AssetPolicyParser.parseJobs(jobsMap));
                        }

                        if (fm.get("appearance") instanceof Map<?, ?> appearance) {
                            Map<String, Object> avatarMeta = new LinkedHashMap<>();
                            Map<String, Object> options = info.getOptions() != null
                                    ? new LinkedHashMap<>(info.getOptions()) : new LinkedHashMap<>();
                            options.put("__avatar", avatarMeta);
                            info.setOptions(options);
                            avatarMeta.put("appearance", appearance);
                            Object avatarUrl = appearance.get("avatar_url");
                            if (avatarUrl == null) {
                                avatarUrl = appearance.get("avatarUrl");
                            }
                            if (avatarUrl instanceof String raw && !raw.isBlank()) {
                                avatarMeta.put("avatarUrl", raw);
                            }
                        }
                    }
                } catch (Exception e) {
                    for (String line : frontmatter.split("\n")) {
                        if (line.startsWith("description:")) {
                            info.setDescription(line.substring("description:".length()).trim());
                        } else if (line.startsWith("display_name:")) {
                            info.setDisplayName(line.substring("display_name:".length()).trim());
                        }
                    }
                }

                info.setPrompt(promptBody);
            }
        } else {
            info.setPrompt(content);
        }

        if (info.getDescription() == null) {
            info.setDescription(name + " agent");
        }
        return info;
    }
}
