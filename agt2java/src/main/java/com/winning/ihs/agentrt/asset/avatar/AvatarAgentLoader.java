package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.asset.agent.AgentFileParser;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.space.DgSpacePaths;
import com.winning.ihs.agentrt.rest.loader.DgSpaceAssetUrl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 从分身 {@code .agent/agent.md} 加载 {@link AvatarInfo}（frontmatter 策略 + 正文身份 + 人格 md 组合）。
 */
public final class AvatarAgentLoader {

    private static final Logger log = LoggerFactory.getLogger(AvatarAgentLoader.class);
    private static final AgentFileParser FILE_PARSER = new AgentFileParser();

    private AvatarAgentLoader() {}

    @SuppressWarnings("unchecked")
    public static AvatarInfo load(AvatarSpaceEntry entry, String userId) {
        try {
            Path configFile = entry.configFile();
            Path dotAgent = configFile.getParent();
            Path avatarWorkspace = dotAgent.getParent();

            String content = Files.readString(configFile);
            Map<String, Object> frontmatter = parseFrontmatter(content);
            AgentInfo parsed = FILE_PARSER.parseAgentMd(entry.avatarDir(), content);

            String instanceId = stringVal(frontmatter.get("instance_id"));
            if (instanceId == null) instanceId = stringVal(frontmatter.get("instanceId"));
            if (instanceId == null && frontmatter.get("name") instanceof String n) instanceId = n.trim();
            if (instanceId == null || instanceId.isBlank()) {
                instanceId = entry.avatarDir();
            }

            String displayName = parsed.getDisplayName();
            if (displayName == null) displayName = stringVal(frontmatter.get("display_name"));
            if (displayName == null) displayName = stringVal(frontmatter.get("displayName"));
            if (displayName == null) displayName = stringVal(frontmatter.get("instance_name"));
            if (displayName == null) displayName = stringVal(frontmatter.get("instanceName"));

            String prompt = AvatarPromptComposer.composeWithIdentity(dotAgent, parsed.getPrompt());
            warnMissingRequiredFiles(dotAgent, entry.avatarDir());

            AvatarInfoBuilder builder = AvatarInfo.avatarBuilder()
                    .fromAgent(parsed)
                    .name(instanceId)
                    .instanceId(instanceId)
                    .userId(userId)
                    .avatarDir(entry.avatarDir())
                    .workspaceRoot(avatarWorkspace.toString())
                    .displayName(displayName != null ? displayName : instanceId)
                    .prompt(prompt);

            if (frontmatter.get("instance_name") instanceof String sn) builder.instanceName(sn);

            Map<String, Object> avatarMeta = new LinkedHashMap<>();
            if (frontmatter.get("appearance") instanceof Map<?, ?> appearance) {
                DgSpaceAssetUrl.applyAppearanceToAvatarMeta(avatarMeta, avatarWorkspace, appearance);
                if (avatarMeta.get("appearance") instanceof Map<?, ?> app) {
                    builder.appearance(new LinkedHashMap<>((Map<String, Object>) app));
                }
                if (avatarMeta.get("avatarUrl") instanceof String url) builder.avatarUrl(url);
            }
            if (frontmatter.get("voice") instanceof Map<?, ?> voice) {
                builder.voice(new LinkedHashMap<>((Map<String, Object>) voice));
            }
            if (frontmatter.get("knowledge_bindings") instanceof List<?> kb) {
                builder.knowledgeBindings(new ArrayList<>(kb));
            }

            return builder.build();
        } catch (IOException e) {
            log.warn("Failed to load agent.md {}: {}", entry.configFile(), e.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseFrontmatter(String content) {
        if (content == null || !content.startsWith("---")) {
            return Map.of();
        }
        int end = content.indexOf("---", 3);
        if (end <= 0) {
            return Map.of();
        }
        try {
            Object loaded = new Yaml().load(content.substring(3, end).trim());
            if (loaded instanceof Map<?, ?> map) {
                return (Map<String, Object>) map;
            }
        } catch (Exception ignored) {
            return Map.of();
        }
        return Map.of();
    }

    private static void warnMissingRequiredFiles(Path dotAgent, String avatarId) {
        Path person = dotAgent.resolve(DgSpacePaths.AVATAR_PERSON_DIR);
        for (String fileName : DgSpacePaths.AVATAR_REQUIRED_PERSON_FILES) {
            if (!Files.isRegularFile(person.resolve(fileName))) {
                log.warn("Avatar {} missing required .agent/person/{}", avatarId, fileName);
            }
        }
    }

    private static String stringVal(Object value) {
        if (value instanceof String s && !s.isBlank()) return s.trim();
        if (value instanceof Number n) return String.valueOf(n);
        return null;
    }
}
