package com.winning.ihs.agentrt.core.avatar;

import com.winning.ihs.agentrt.core.agents.*;
import com.winning.ihs.agentrt.core.digitalspace.AvatarSpaceScanner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 从分身 {@code .agent/manifest.yaml} 加载 AgentInfo（策略 + 元数据；prompt 由人格 md 组合）。
 */
public final class AvatarManifestLoader {

    private static final Logger log = LoggerFactory.getLogger(AvatarManifestLoader.class);

    private AvatarManifestLoader() {}

    @SuppressWarnings("unchecked")
    public static AgentInfo load(AvatarSpaceScanner.Entry entry, String userId) {
        try {
            Map<String, Object> manifest = parseYamlFile(entry.configFile());
            if (manifest == null || manifest.isEmpty()) {
                return null;
            }

            String instanceId = stringVal(manifest.get("instance_id"));
            if (instanceId == null) instanceId = stringVal(manifest.get("instanceId"));
            if (instanceId == null || instanceId.isBlank()) {
                log.warn("manifest.yaml missing instance_id: {}", entry.configFile());
                return null;
            }

            AgentInfo info = AgentInfo.builder()
                    .name(instanceId)
                    .mode("primary")
                    .native_(false)
                    .build();

            String displayName = stringVal(manifest.get("display_name"));
            if (displayName == null) displayName = stringVal(manifest.get("displayName"));
            if (displayName == null) displayName = stringVal(manifest.get("instance_name"));
            if (displayName == null) displayName = stringVal(manifest.get("instanceName"));
            info.setDisplayName(displayName != null ? displayName : instanceId);

            if (manifest.get("description") instanceof String d) info.setDescription(d);
            if (manifest.get("mode") instanceof String m) info.setMode(m);
            if (manifest.get("temperature") instanceof Number t) info.setTemperature(t.doubleValue());
            if (manifest.get("steps") instanceof Number s) info.setSteps(s.intValue());

            if (manifest.get("model") instanceof String modelStr) {
                String[] parts = modelStr.split("/", 2);
                if (parts.length == 2) {
                    info.setModel(ModelConfig.builder().providerID(parts[0]).modelID(parts[1]).build());
                }
            }

            if (manifest.get("tools") instanceof Map<?, ?> m) info.setTools(AvatarConfigLoader.parseToolsPolicy(m));
            else info.setTools(ToolsPolicy.builder().allow(List.of()).deny(List.of()).build());

            if (manifest.get("skills") instanceof Map<?, ?> m) info.setSkills(AvatarConfigLoader.parseSkillsPolicy(m));
            else info.setSkills(SkillsPolicy.builder().allow(List.of()).deny(List.of()).build());

            if (manifest.get("mcp") instanceof Map<?, ?> m) info.setMcp(AvatarConfigLoader.parseMcpPolicy(m));
            else info.setMcp(McpPolicy.builder().build());

            if (manifest.get("a2ui") instanceof Map<?, ?> m) info.setA2ui(AvatarConfigLoader.parseA2uiPolicy(m));
            else info.setA2ui(A2uiPolicy.builder().allow(List.of()).deny(List.of()).build());

            Path avatarRoot = entry.configFile().getParent().getParent();
            String prompt = AvatarPromptComposer.loadFromDotAgent(entry.configFile().getParent());
            if (prompt != null && !prompt.isBlank()) {
                info.setPrompt(prompt);
            }

            Map<String, Object> avatarMeta = new LinkedHashMap<>();
            avatarMeta.put("userId", userId);
            avatarMeta.put("instanceId", instanceId);
            avatarMeta.put("avatarDir", entry.avatarDir());
            avatarMeta.put("workspace_root", avatarRoot.toString());
            if (manifest.get("instance_name") instanceof String sn) avatarMeta.put("instanceName", sn);
            if (manifest.get("appearance") instanceof Map<?, ?> appearance) {
                avatarMeta.put("appearance", appearance);
                Object avatarUrl = appearance.get("avatar_url");
                if (avatarUrl == null) avatarUrl = appearance.get("avatarUrl");
                if (avatarUrl instanceof String s) avatarMeta.put("avatarUrl", s);
            }
            if (manifest.get("voice") instanceof Map<?, ?> voice) avatarMeta.put("voice", voice);
            if (manifest.get("knowledge_bindings") instanceof List<?> kb) avatarMeta.put("knowledgeBindings", kb);

            Map<String, Object> options = info.getOptions() != null
                    ? new LinkedHashMap<>(info.getOptions()) : new LinkedHashMap<>();
            options.put("__avatar", avatarMeta);
            info.setOptions(options);
            return info;
        } catch (IOException e) {
            log.warn("Failed to load manifest {}: {}", entry.configFile(), e.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseYamlFile(Path file) throws IOException {
        Yaml yaml = new Yaml();
        Object loaded = yaml.load(Files.readString(file));
        if (loaded instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return null;
    }

    private static String stringVal(Object value) {
        return value instanceof String s && !s.isBlank() ? s.trim() : null;
    }
}
