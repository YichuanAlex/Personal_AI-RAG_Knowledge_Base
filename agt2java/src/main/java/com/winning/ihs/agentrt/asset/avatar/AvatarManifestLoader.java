package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.asset.agent.ModelConfig;
import com.winning.ihs.agentrt.rest.loader.DgSpaceAssetUrl;
import com.winning.ihs.agentrt.asset.policy.AssetPolicyParser;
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
 * 从分身 {@code .agent/manifest.yaml} 加载 {@link AvatarInfo}（策略 + 元数据；prompt 由人格 md 组合）。
 */
public final class AvatarManifestLoader {

    private static final Logger log = LoggerFactory.getLogger(AvatarManifestLoader.class);

    private AvatarManifestLoader() {}

    @SuppressWarnings("unchecked")
    public static AvatarInfo load(AvatarSpaceEntry entry, String userId) {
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

            String displayName = stringVal(manifest.get("display_name"));
            if (displayName == null) displayName = stringVal(manifest.get("displayName"));
            if (displayName == null) displayName = stringVal(manifest.get("instance_name"));
            if (displayName == null) displayName = stringVal(manifest.get("instanceName"));

            Path personDir = entry.configFile().getParent();
            Path avatarWorkspace = personDir.getParent().getParent();
            String prompt = AvatarPromptComposer.loadFromDotAgent(personDir);

            AvatarInfoBuilder builder = AvatarInfo.avatarBuilder()
                    .name(instanceId)
                    .mode("primary")
                    .native_(false)
                    .userId(userId)
                    .instanceId(instanceId)
                    .avatarDir(entry.avatarDir())
                    .workspaceRoot(avatarWorkspace.toString())
                    .displayName(displayName != null ? displayName : instanceId);

            if (manifest.get("description") instanceof String d) builder.description(d);
            if (manifest.get("mode") instanceof String m) builder.mode(m);
            if (manifest.get("temperature") instanceof Number t) builder.temperature(t.doubleValue());
            if (manifest.get("steps") instanceof Number s) builder.steps(s.intValue());
            if (prompt != null && !prompt.isBlank()) builder.prompt(prompt);

            if (manifest.get("model") instanceof String modelStr) {
                String[] parts = modelStr.split("/", 2);
                if (parts.length == 2) {
                    builder.model(ModelConfig.builder().providerID(parts[0]).modelID(parts[1]).build());
                }
            }

            builder.tools(AssetPolicyParser.parseTools(manifest.get("tools")));
            builder.skills(AssetPolicyParser.parseSkills(manifest.get("skills")));
            builder.mcp(AssetPolicyParser.parseMcp(manifest.get("mcp")));
            builder.a2ui(AssetPolicyParser.parseA2ui(manifest.get("a2ui")));

            if (manifest.get("rest") instanceof Map<?, ?> m) builder.rest(AssetPolicyParser.parseRest(m));
            if (manifest.get("dbs") instanceof Map<?, ?> m) builder.dbs(AssetPolicyParser.parseDbs(m));
            if (manifest.get("jobs") instanceof Map<?, ?> m) builder.jobs(AssetPolicyParser.parseJobs(m));

            if (manifest.get("instance_name") instanceof String sn) builder.instanceName(sn);

            Map<String, Object> avatarMeta = new LinkedHashMap<>();
            if (manifest.get("appearance") instanceof Map<?, ?> appearance) {
                DgSpaceAssetUrl.applyAppearanceToAvatarMeta(avatarMeta, avatarWorkspace, appearance);
                if (avatarMeta.get("appearance") instanceof Map<?, ?> app) {
                    builder.appearance(new LinkedHashMap<>((Map<String, Object>) app));
                }
                if (avatarMeta.get("avatarUrl") instanceof String url) builder.avatarUrl(url);
            }
            if (manifest.get("voice") instanceof Map<?, ?> voice) {
                builder.voice(new LinkedHashMap<>((Map<String, Object>) voice));
            }
            if (manifest.get("knowledge_bindings") instanceof List<?> kb) {
                builder.knowledgeBindings(new ArrayList<>(kb));
            }

            return builder.build();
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
