package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.asset.agent.AgentFileParser;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.ModelConfig;
import com.winning.ihs.agentrt.asset.policy.AssetPolicyParser;
import com.winning.ihs.agentrt.rest.loader.DgSpaceAssetUrl;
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

    public static List<AvatarInfo> loadAvatars(Path userRepoPath, String userId) {
        try {
            List<AvatarSpaceEntry> entries = AvatarSpaceScanner.scan(userRepoPath);
            if (entries.isEmpty()) {
                return loadAvatarsFromInstanceDir(userRepoPath, userId);
            }
            List<AvatarInfo> result = new ArrayList<>();
            for (AvatarSpaceEntry entry : entries) {
                AvatarInfo info;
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

    private static List<AvatarInfo> loadAvatarsFromInstanceDir(Path repoPath, String userId) {
        Path instanceDir = repoPath.resolve("instance");
        if (!Files.isDirectory(instanceDir)) {
            return List.of();
        }
        List<AvatarInfo> result = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(instanceDir, Files::isDirectory)) {
            for (Path dir : stream) {
                AvatarInfo info = loadOneAvatar(dir, userId, dir.getFileName().toString());
                if (info != null) result.add(info);
            }
        } catch (IOException e) {
            log.warn("Failed to scan avatar instances under {}: {}", instanceDir, e.getMessage());
        }
        return result;
    }

    private static AvatarInfo loadFromAgentMd(AvatarSpaceEntry entry, String userId) {
        try {
            String content = Files.readString(entry.configFile());
            AgentInfo parsed = FILE_PARSER.parseAgentMd(entry.avatarDir(), content);
            Path workspaceRoot = entry.configFile().getParent().getParent();
            return AvatarInfo.avatarBuilder()
                    .fromAgent(parsed)
                    .userId(userId)
                    .instanceId(entry.avatarDir())
                    .avatarDir(entry.avatarDir())
                    .workspaceRoot(workspaceRoot.toString())
                    .build();
        } catch (IOException e) {
            log.warn("Failed to load avatar from {}: {}", entry.configFile(), e.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static AvatarInfo loadOneAvatar(Path dirPath, String userId, String instanceId) {
        Map<String, Object> avatarYaml = parseAvatarYaml(dirPath.resolve("avatar.yaml"));
        if (avatarYaml == null) return null;

        String prompt = AvatarPromptComposer.loadComposedPersonality(dirPath);

        Object displayName = avatarYaml.get("display_name");
        if (displayName == null) displayName = avatarYaml.get("displayName");
        Object instanceName = avatarYaml.get("instance_name");
        if (instanceName == null) instanceName = avatarYaml.get("instanceName");

        AvatarInfoBuilder builder = AvatarInfo.avatarBuilder()
                .name(instanceId)
                .mode("primary")
                .native_(false)
                .userId(userId)
                .instanceId(instanceId)
                .avatarDir(instanceId)
                .workspaceRoot(dirPath.toString())
                .displayName(displayName instanceof String s ? s
                        : instanceName instanceof String sn ? sn : instanceId);

        if (instanceName instanceof String sn) builder.instanceName(sn);
        if (avatarYaml.get("description") instanceof String d) builder.description(d);
        if (avatarYaml.get("mode") instanceof String m) builder.mode(m);
        if (avatarYaml.get("temperature") instanceof Number t) builder.temperature(t.doubleValue());
        if (avatarYaml.get("steps") instanceof Number s) builder.steps(s.intValue());
        if (prompt != null && !prompt.isBlank()) builder.prompt(prompt);

        if (avatarYaml.get("model") instanceof String modelStr) {
            String[] parts = modelStr.split("/", 2);
            if (parts.length == 2) {
                builder.model(ModelConfig.builder().providerID(parts[0]).modelID(parts[1]).build());
            }
        }

        builder.tools(AssetPolicyParser.parseTools(avatarYaml.get("tools")));
        builder.skills(AssetPolicyParser.parseSkills(avatarYaml.get("skills")));
        builder.mcp(AssetPolicyParser.parseMcp(avatarYaml.get("mcp")));
        builder.a2ui(AssetPolicyParser.parseA2ui(avatarYaml.get("a2ui")));
        if (avatarYaml.get("rest") instanceof Map<?, ?> m) builder.rest(AssetPolicyParser.parseRest(m));
        if (avatarYaml.get("dbs") instanceof Map<?, ?> m) builder.dbs(AssetPolicyParser.parseDbs(m));
        if (avatarYaml.get("jobs") instanceof Map<?, ?> m) builder.jobs(AssetPolicyParser.parseJobs(m));

        Map<String, Object> avatarMeta = new LinkedHashMap<>();
        if (avatarYaml.get("appearance") instanceof Map<?, ?> appearance) {
            DgSpaceAssetUrl.applyAppearanceToAvatarMeta(avatarMeta, dirPath, appearance);
            if (avatarMeta.get("appearance") instanceof Map<?, ?> app) {
                builder.appearance(new LinkedHashMap<>((Map<String, Object>) app));
            }
            if (avatarMeta.get("avatarUrl") instanceof String url) builder.avatarUrl(url);
        }
        if (avatarYaml.get("voice") instanceof Map<?, ?> voice) {
            builder.voice(new LinkedHashMap<>((Map<String, Object>) voice));
        }
        if (avatarYaml.get("knowledge_bindings") instanceof List<?> kb) {
            builder.knowledgeBindings(new ArrayList<>(kb));
        }

        return builder.build();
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

}