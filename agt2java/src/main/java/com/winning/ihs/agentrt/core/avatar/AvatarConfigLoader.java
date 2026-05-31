package com.winning.ihs.agentrt.core.avatar;

import com.winning.ihs.agentrt.base.service.AgentFileParser;
import com.winning.ihs.agentrt.core.agents.*;
import com.winning.ihs.agentrt.core.config.AvatarAuthConfig;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.digitalspace.AvatarSpaceScanner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * 分身仓库扫描与 AgentInfo 构建 — 对应 TS AvatarConfigLoader.ts。
 */
public class AvatarConfigLoader {

    private static final Logger log = LoggerFactory.getLogger(AvatarConfigLoader.class);
    private static final AgentFileParser FILE_PARSER = new AgentFileParser();

    public static List<AgentInfo> loadAvatars(Path userRepoPath, String userId) {
        try {
            List<AvatarSpaceScanner.Entry> entries = AvatarSpaceScanner.scan(userRepoPath);
            if (entries.isEmpty()) {
                return loadAvatarsFromInstanceDir(userRepoPath, userId);
            }
            List<AgentInfo> result = new ArrayList<>();
            for (AvatarSpaceScanner.Entry entry : entries) {
                AgentInfo info;
                if (entry.manifest()) {
                    info = AvatarManifestLoader.load(entry, userId);
                } else if (entry.legacy()) {
                    info = loadOneAvatar(entry.configFile().getParent(), userId, entry.avatarDir());
                } else {
                    info = loadFromAgentMd(entry, userId);
                }
                if (info != null) result.add(info);
            }
            return result;
        } catch (IOException e) {
            log.warn("Failed to scan avatars under {}: {}", userRepoPath, e.getMessage());
            return List.of();
        }
    }

    private static List<AgentInfo> loadAvatarsFromInstanceDir(Path repoPath, String userId) {
        Path instanceDir = repoPath.resolve("instance");
        if (!Files.isDirectory(instanceDir)) {
            return List.of();
        }
        List<AgentInfo> result = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(instanceDir, Files::isDirectory)) {
            for (Path dir : stream) {
                AgentInfo info = loadOneAvatar(dir, userId, dir.getFileName().toString());
                if (info != null) result.add(info);
            }
        } catch (IOException e) {
            log.warn("Failed to scan avatar instances under {}: {}", instanceDir, e.getMessage());
        }
        return result;
    }

    private static AgentInfo loadFromAgentMd(AvatarSpaceScanner.Entry entry, String userId) {
        try {
            String content = Files.readString(entry.configFile());
            AgentInfo info = FILE_PARSER.parseAgentMd(entry.avatarDir(), content);
            Path workspaceRoot = entry.configFile().getParent().getParent();

            Map<String, Object> avatarMeta = new LinkedHashMap<>();
            avatarMeta.put("userId", userId);
            avatarMeta.put("instanceId", entry.avatarDir());
            avatarMeta.put("workspace_root", workspaceRoot.toString());

            Map<String, Object> options = info.getOptions() != null
                    ? new LinkedHashMap<>(info.getOptions()) : new LinkedHashMap<>();
            options.put("__avatar", avatarMeta);
            info.setOptions(options);
            return info;
        } catch (IOException e) {
            log.warn("Failed to load avatar from {}: {}", entry.configFile(), e.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static AgentInfo loadOneAvatar(Path dirPath, String userId, String instanceId) {
        Map<String, Object> avatarYaml = parseAvatarYaml(dirPath.resolve("avatar.yaml"));
        if (avatarYaml == null) return null;

        AvatarPromptComposer.Personality personality = AvatarPromptComposer.loadPersonality(dirPath);
        String prompt = AvatarPromptComposer.compose(personality);

        AgentInfo info = AgentInfo.builder()
                .name(instanceId)
                .mode("primary")
                .native_(false)
                .build();

        Object displayName = avatarYaml.get("display_name");
        if (displayName == null) displayName = avatarYaml.get("displayName");
        Object instanceName = avatarYaml.get("instance_name");
        if (instanceName == null) instanceName = avatarYaml.get("instanceName");
        info.setDisplayName(displayName instanceof String s ? s
                : instanceName instanceof String sn ? sn : instanceId);
        if (avatarYaml.get("description") instanceof String d) info.setDescription(d);
        if (avatarYaml.get("mode") instanceof String m) info.setMode(m);
        if (avatarYaml.get("temperature") instanceof Number t) info.setTemperature(t.doubleValue());
        if (avatarYaml.get("steps") instanceof Number s) info.setSteps(s.intValue());
        if (prompt != null && !prompt.isBlank()) info.setPrompt(prompt);

        if (avatarYaml.get("model") instanceof String modelStr) {
            String[] parts = modelStr.split("/", 2);
            if (parts.length == 2) {
                info.setModel(ModelConfig.builder().providerID(parts[0]).modelID(parts[1]).build());
            }
        }

        if (avatarYaml.get("tools") instanceof Map<?, ?> m) info.setTools(parseToolsPolicy(m));
        else info.setTools(ToolsPolicy.builder().allow(List.of()).deny(List.of()).build());
        if (avatarYaml.get("skills") instanceof Map<?, ?> m) info.setSkills(parseSkillsPolicy(m));
        else info.setSkills(SkillsPolicy.builder().allow(List.of()).deny(List.of()).build());
        if (avatarYaml.get("mcp") instanceof Map<?, ?> m) info.setMcp(parseMcpPolicy(m));
        else info.setMcp(McpPolicy.builder().build());
        if (avatarYaml.get("a2ui") instanceof Map<?, ?> m) info.setA2ui(parseA2uiPolicy(m));
        else info.setA2ui(A2uiPolicy.builder().allow(List.of()).deny(List.of()).build());

        Map<String, Object> avatarMeta = new LinkedHashMap<>();
        avatarMeta.put("userId", userId);
        avatarMeta.put("instanceId", instanceId);
        if (instanceName instanceof String sn) avatarMeta.put("instanceName", sn);
        if (avatarYaml.get("appearance") instanceof Map<?, ?> appearance) {
            Object avatarUrl = appearance.get("avatar_url");
            if (avatarUrl == null) avatarUrl = appearance.get("avatarUrl");
            if (avatarUrl instanceof String s) avatarMeta.put("avatarUrl", s);
            avatarMeta.put("appearance", appearance);
        }
        if (avatarYaml.get("voice") instanceof Map<?, ?> voice) avatarMeta.put("voice", voice);
        if (avatarYaml.get("knowledge_bindings") instanceof List<?> kb) avatarMeta.put("knowledgeBindings", kb);

        Map<String, Object> options = new LinkedHashMap<>();
        options.put("__avatar", avatarMeta);
        info.setOptions(options);
        return info;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseAvatarYaml(Path filePath) {
        if (!Files.isRegularFile(filePath)) return null;
        try {
            Yaml yaml = new Yaml();
            Object loaded = yaml.load(Files.readString(filePath));
            if (loaded instanceof Map<?, ?> map) {
                return (Map<String, Object>) map;
            }
        } catch (Exception e) {
            log.warn("Failed to parse avatar.yaml {}: {}", filePath, e.getMessage());
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public static ToolsPolicy parseToolsPolicy(Map<?, ?> map) {
        ToolsPolicy policy = ToolsPolicy.builder().build();
        if (map.get("allow") instanceof List<?> l) policy.setAllow(toStringList(l));
        if (map.get("deny") instanceof List<?> l) policy.setDeny(toStringList(l));
        if (map.get("ask") instanceof List<?> l) policy.setAsk(toStringList(l));
        return policy;
    }

    public static SkillsPolicy parseSkillsPolicy(Map<?, ?> map) {
        SkillsPolicy policy = SkillsPolicy.builder().build();
        if (map.get("allow") instanceof List<?> l) policy.setAllow(toStringList(l));
        if (map.get("deny") instanceof List<?> l) policy.setDeny(toStringList(l));
        if (map.get("ask") instanceof List<?> l) policy.setAsk(toStringList(l));
        return policy;
    }

    public static A2uiPolicy parseA2uiPolicy(Map<?, ?> map) {
        A2uiPolicy policy = A2uiPolicy.builder().build();
        if (map.get("allow") instanceof List<?> l) policy.setAllow(toStringList(l));
        if (map.get("deny") instanceof List<?> l) policy.setDeny(toStringList(l));
        if (map.get("ask") instanceof List<?> l) policy.setAsk(toStringList(l));
        return policy;
    }

    public static McpPolicy parseMcpPolicy(Map<?, ?> map) {
        McpPolicy policy = McpPolicy.builder().build();
        if (map.get("allow") instanceof Map<?, ?> allow) policy.setAllow(toStringListMap(allow));
        if (map.get("deny") instanceof Map<?, ?> deny) policy.setDeny(toStringListMap(deny));
        if (map.get("ask") instanceof Map<?, ?> ask) policy.setAsk(toStringListMap(ask));
        return policy;
    }

    private static List<String> toStringList(List<?> list) {
        return list.stream().map(String::valueOf).toList();
    }

    private static Map<String, List<String>> toStringListMap(Map<?, ?> map) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            if (e.getValue() instanceof List<?> l) {
                result.put(String.valueOf(e.getKey()), toStringList(l));
            }
        }
        return result;
    }
}