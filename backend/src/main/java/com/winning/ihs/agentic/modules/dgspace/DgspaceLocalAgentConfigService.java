package com.winning.ihs.agentic.modules.dgspace;

import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 本地智能体/分身配置 — 直接读写物料库 .agent 目录下的 md 文件。
 */
@Service
public class DgspaceLocalAgentConfigService {

    private static final Logger log = LoggerFactory.getLogger(DgspaceLocalAgentConfigService.class);

    private static final List<String> AVATAR_PERSON_FILES = List.of(
            "person/user.md",
            "person/soul.md",
            "person/rules.md"
    );

    private final GitDspaceSyncProperties props;
    private final Path dgspaceRepoRoot;
    private final DgspaceLocalResourceService resourceService;

    public DgspaceLocalAgentConfigService(GitDspaceSyncProperties props,
                                          @Lazy DgspaceLocalResourceService resourceService,
                                          @Value("${agentrt.dgspace.repo-root:./dgspace}") String dgspaceRepoRoot) {
        this.props = props;
        this.resourceService = resourceService;
        this.dgspaceRepoRoot = Path.of(dgspaceRepoRoot).toAbsolutePath().normalize();
    }

    public record ResourceBindings(
            List<String> skills,
            List<String> tools,
            List<String> mcp,
            List<String> a2ui
    ) {}

    public record ParsedSummary(
            String name,
            String displayName,
            String description,
            String mode,
            String model,
            String instanceId,
            String instanceName,
            Integer steps,
            String version,
            String welcomeMessage,
            String promptBody
    ) {}

    public record AgentConfigDetail(
            String kind,
            String id,
            String directory,
            boolean syncedFromCenter,
            boolean readOnly,
            Map<String, String> configFiles,
            ParsedSummary parsed,
            ResourceBindings bindings,
            String appearancePath,
            String avatarUrl
    ) {}

    public record AgentConfigSaveRequest(
            String kind,
            String id,
            String userCode,
            Map<String, String> configFiles
    ) {}

    public AgentConfigDetail getConfig(String kind, String id, String userCode) {
        Path target = resolveTarget(kind, id, userCode);
        if (target == null || !Files.isDirectory(target)) {
            return null;
        }
        Path dotAgent = target.resolve(".agent");
        if (!Files.isDirectory(dotAgent)) {
            return null;
        }
        boolean synced = Files.exists(dotAgent.resolve(".synced-from"));
        Map<String, String> files = readConfigFiles(dotAgent, kind);
        if (files.isEmpty()) {
            return null;
        }
        ParsedSummary parsed = parseSummary(files.get("agent.md"));
        ResourceBindings bindings = resourceService.scanBindings(dotAgent);
        String appearancePath = resolveAppearancePath(files.get("agent.md"), dotAgent);
        String avatarUrl = resourceService.resolveAvatarAssetUrl(target, appearancePath);
        return new AgentConfigDetail(
                kind,
                id,
                target.toString(),
                synced,
                synced,
                files,
                parsed,
                bindings,
                appearancePath,
                avatarUrl
        );
    }

    public void updateAgentMdAppearance(Path agentMd, String appearancePath) throws IOException {
        if (agentMd == null || appearancePath == null || appearancePath.isBlank()) {
            throw new IllegalArgumentException("appearancePath 不能为空");
        }
        if (!Files.isRegularFile(agentMd)) {
            throw new IllegalArgumentException("agent.md 不存在");
        }
        String raw = Files.readString(agentMd, StandardCharsets.UTF_8);
        FrontmatterParts parts = splitFrontmatter(raw);
        LinkedHashMap<String, Object> data = new LinkedHashMap<>(parseFrontmatterMap(parts.frontmatter()));

        LinkedHashMap<String, Object> appearance = new LinkedHashMap<>();
        Object existing = data.get("appearance");
        if (existing instanceof Map<?, ?> map) {
            map.forEach((k, v) -> appearance.put(String.valueOf(k), v));
        }
        appearance.put("avatar_url", appearancePath.trim());
        data.put("appearance", appearance);

        String newFrontmatter;
        if (parts.frontmatter().trim().startsWith("{")) {
            newFrontmatter = new com.fasterxml.jackson.databind.ObjectMapper()
                    .writerWithDefaultPrettyPrinter()
                    .writeValueAsString(data);
        } else {
            newFrontmatter = new Yaml().dump(data).trim();
        }

        String body = parts.body() != null ? parts.body() : "";
        if (!body.isEmpty() && !body.startsWith("\n")) {
            body = "\n" + body;
        }
        writeAtomically(agentMd, "---\n" + newFrontmatter + "\n---" + body);
    }

    public void saveConfig(AgentConfigSaveRequest request) throws IOException {
        if (request == null || request.configFiles() == null || request.configFiles().isEmpty()) {
            throw new IllegalArgumentException("configFiles 不能为空");
        }
        Path target = resolveTarget(request.kind(), request.id(), request.userCode());
        if (target == null || !Files.isDirectory(target)) {
            throw new IllegalArgumentException("目录不存在");
        }
        Path dotAgent = target.resolve(".agent");
        if (!Files.isDirectory(dotAgent)) {
            throw new IllegalArgumentException(".agent 目录不存在");
        }
        if (Files.exists(dotAgent.resolve(".synced-from"))) {
            throw new IllegalArgumentException("来自中心召唤的智能体/分身不可编辑");
        }

        Map<String, String> allowed = readConfigFiles(dotAgent, request.kind());
        for (Map.Entry<String, String> entry : request.configFiles().entrySet()) {
            String key = normalizeConfigKey(entry.getKey());
            if (!allowed.containsKey(key)) {
                throw new IllegalArgumentException("不允许写入: " + key);
            }
            writeAtomically(dotAgent.resolve(key), entry.getValue() != null ? entry.getValue() : "");
        }
    }

    private Map<String, String> readConfigFiles(Path dotAgent, String kind) {
        LinkedHashMap<String, String> files = new LinkedHashMap<>();
        readFileIfPresent(dotAgent.resolve("agent.md"), files, "agent.md");
        if ("avatar".equalsIgnoreCase(kind)) {
            for (String rel : AVATAR_PERSON_FILES) {
                readFileIfPresent(dotAgent.resolve(rel), files, rel);
            }
        }
        return files;
    }

    private static void readFileIfPresent(Path file, Map<String, String> files, String key) {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            files.put(key, Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            log.warn("Read config file failed: {} ({})", file, e.getMessage());
        }
    }

    private static String resolveAppearancePath(String agentMd, Path dotAgent) {
        String fromFrontmatter = extractAppearanceAvatarPath(agentMd);
        if (fromFrontmatter != null) {
            return fromFrontmatter;
        }
        Path personDir = dotAgent.resolve("person");
        if (!Files.isDirectory(personDir)) {
            return null;
        }
        for (String ext : List.of("png", "jpg", "jpeg", "webp", "svg")) {
            Path file = personDir.resolve("avatar." + ext);
            if (Files.isRegularFile(file)) {
                return ".agent/person/avatar." + ext;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static String extractAppearanceAvatarPath(String agentMd) {
        if (agentMd == null || agentMd.isBlank()) {
            return null;
        }
        FrontmatterParts parts = splitFrontmatter(agentMd);
        Map<String, Object> data = parseFrontmatterMap(parts.frontmatter());
        Object appearance = data.get("appearance");
        if (!(appearance instanceof Map<?, ?> map)) {
            return null;
        }
        return firstNonBlank(
                stringValue(map.get("avatar_url")),
                stringValue(map.get("avatarUrl"))
        );
    }

    @SuppressWarnings("unchecked")
    private ParsedSummary parseSummary(String agentMd) {
        if (agentMd == null || agentMd.isBlank()) {
            return new ParsedSummary(null, null, null, null, null, null, null, null, null, null, "");
        }
        FrontmatterParts parts = splitFrontmatter(agentMd);
        Map<String, Object> data = parseFrontmatterMap(parts.frontmatter());
        String body = parts.body() != null ? parts.body().trim() : "";

        String name = stringValue(data.get("name"));
        String displayName = firstNonBlank(
                stringValue(data.get("display_name")),
                stringValue(data.get("displayName")),
                stringValue(data.get("instance_name")),
                stringValue(data.get("instanceName")),
                name
        );
        String description = stringValue(data.get("description"));
        String mode = stringValue(data.get("mode"));
        String model = stringValue(data.get("model"));
        String instanceId = firstNonBlank(
                stringValue(data.get("instance_id")),
                stringValue(data.get("instanceId"))
        );
        String instanceName = firstNonBlank(
                stringValue(data.get("instance_name")),
                stringValue(data.get("instanceName")),
                displayName
        );
        Integer steps = intValue(data.get("steps"));
        String version = stringValue(data.get("version"));
        String welcome = firstNonBlank(
                stringValue(data.get("welcome_message")),
                stringValue(data.get("welcomeMessage"))
        );

        return new ParsedSummary(
                name,
                displayName,
                description,
                mode,
                model,
                instanceId,
                instanceName,
                steps,
                version,
                welcome,
                body
        );
    }

    private Path resolveTarget(String kind, String id, String userCode) {
        String safeId = sanitizeId(id);
        if (safeId == null) {
            return null;
        }
        if ("avatar".equalsIgnoreCase(kind)) {
            String safeUser = sanitizeId(userCode);
            if (safeUser == null) {
                return null;
            }
            return dgspaceDoppelUserRoot(safeUser).resolve(safeId).toAbsolutePath().normalize();
        }
        if ("agent".equalsIgnoreCase(kind)) {
            return dgspaceAgentsRoot().resolve(safeId).toAbsolutePath().normalize();
        }
        return null;
    }

    private static String normalizeConfigKey(String key) {
        if (key == null) {
            return "";
        }
        return key.replace('\\', '/').replaceAll("^/+", "").trim();
    }

    private static void writeAtomically(Path target, String content) throws IOException {
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = Files.createTempFile(parent != null ? parent : target.getParent(), ".cfg-", ".tmp");
        try {
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private record FrontmatterParts(String frontmatter, String body) {}

    private static FrontmatterParts splitFrontmatter(String raw) {
        String trimmed = raw.trim();
        if (!trimmed.startsWith("---")) {
            return new FrontmatterParts("", raw);
        }
        int end = trimmed.indexOf("\n---", 3);
        if (end < 0) {
            return new FrontmatterParts("", raw);
        }
        String fm = trimmed.substring(3, end).trim();
        String body = trimmed.substring(end + 4);
        return new FrontmatterParts(fm, body);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseFrontmatterMap(String frontmatter) {
        if (frontmatter == null || frontmatter.isBlank()) {
            return Map.of();
        }
        String trimmed = frontmatter.trim();
        try {
            if (trimmed.startsWith("{")) {
                Object json = new com.fasterxml.jackson.databind.ObjectMapper().readValue(trimmed, Map.class);
                if (json instanceof Map<?, ?> map) {
                    LinkedHashMap<String, Object> result = new LinkedHashMap<>();
                    map.forEach((k, v) -> result.put(String.valueOf(k), v));
                    return result;
                }
            }
            Object yaml = new Yaml().load(trimmed);
            if (yaml instanceof Map<?, ?> map) {
                LinkedHashMap<String, Object> result = new LinkedHashMap<>();
                map.forEach((k, v) -> result.put(String.valueOf(k), v));
                return result;
            }
        } catch (Exception e) {
            log.warn("Parse frontmatter failed: {}", e.getMessage());
        }
        return Map.of();
    }

    private static String stringValue(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private static Integer intValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private static String sanitizeId(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty() || s.contains("..") || s.contains("/") || s.contains("\\") || s.startsWith(".")) {
            return null;
        }
        return s;
    }

    private Path dgspaceRoot() {
        return dgspaceRepoRoot;
    }

    private Path dgspaceAgentsRoot() {
        return dgspaceRoot().resolve(props.getAgents().getLocal());
    }

    private Path dgspaceDoppelUserRoot(String userCode) {
        return dgspaceRoot().resolve(props.getUser().getLocal()).resolve(userCode);
    }
}
