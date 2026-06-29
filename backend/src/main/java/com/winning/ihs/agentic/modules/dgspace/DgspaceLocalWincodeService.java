package com.winning.ihs.agentic.modules.dgspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import com.winning.ihs.agentic.config.WincodeLocalProperties;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * WinCode 技能本地安装 — 仅 clone 到 {@code agentrt.dgspace.repo-root}（如 zhaohuan_dgspace），不写库、不同步 Git。
 */
@Service
public class DgspaceLocalWincodeService {

    private static final Logger log = LoggerFactory.getLogger(DgspaceLocalWincodeService.class);
    private static final String SOURCE_FILE = ".wincode-source.json";
    private static final String TARGET_USER = "USER";
    private static final String TARGET_AVATAR = "AVATAR";
    private static final String TARGET_APP_AGENT = "APP_AGENT";

    private final GitDspaceSyncProperties props;
    private final WincodeLocalProperties wincodeProps;
    private final LocalWincodeGitCloneService gitCloneService;
    private final ObjectMapper objectMapper;
    private final Path dgspaceRepoRoot;

    public DgspaceLocalWincodeService(
            GitDspaceSyncProperties props,
            WincodeLocalProperties wincodeProps,
            LocalWincodeGitCloneService gitCloneService,
            ObjectMapper objectMapper,
            @Value("${agentrt.dgspace.repo-root:./dgspace}") String dgspaceRepoRoot
    ) {
        this.props = props;
        this.wincodeProps = wincodeProps;
        this.gitCloneService = gitCloneService;
        this.objectMapper = objectMapper;
        this.dgspaceRepoRoot = Path.of(dgspaceRepoRoot).toAbsolutePath().normalize();
    }

    public record WincodeTarget(String type, String id) {
    }

    public record WincodeInstallRequest(
            String remoteUrl,
            String defaultBranch,
            String skillCode,
            String skillName,
            String description,
            String repoId,
            List<WincodeTarget> targets
    ) {
    }

    public record WincodeInstallItemResult(
            String remoteUrl,
            String targetType,
            String targetId,
            boolean success,
            String message,
            String packagePath
    ) {
    }

    public record WincodeInstallResult(List<WincodeInstallItemResult> results) {
    }

    public record WincodeBindingReport(
            String remoteUrl,
            List<Map<String, Object>> users,
            List<Map<String, Object>> avatars,
            List<Map<String, Object>> appAgents
    ) {
    }

    public record WincodeInstalledResponse(List<String> remoteUrls) {
    }

    public WincodeInstallResult install(WincodeInstallRequest request, String userCode) {
        if (request == null || request.remoteUrl() == null || request.remoteUrl().isBlank()) {
            throw new IllegalArgumentException("remoteUrl 不能为空");
        }
        if (!wincodeProps.hasPat()) {
            throw new IllegalArgumentException("未配置 WinCode TFS PAT（agentic.wincode.tfs-pat 或 AGENTCC_TAXONOMY_WINCODE_PAT）");
        }
        String safeUserCode = requireUserCode(userCode);
        List<WincodeTarget> targets = normalizeTargets(request, safeUserCode);
        if (targets.isEmpty()) {
            throw new IllegalArgumentException("请至少选择一个绑定目标");
        }
        validateMutex(targets, safeUserCode);

        String remoteUrl = request.remoteUrl().trim();
        String branch = defaultText(request.defaultBranch(), "master");
        Path clonedRoot = null;
        List<WincodeInstallItemResult> results = new ArrayList<>();
        try {
            clonedRoot = gitCloneService.cloneToTemp(remoteUrl, branch, wincodeProps.getTfsPat().trim());
            String skillCode = resolveSkillCode(clonedRoot, request.skillCode());
            for (WincodeTarget target : targets) {
                results.add(deployTarget(remoteUrl, request, safeUserCode, skillCode, clonedRoot, target));
            }
        } catch (IOException error) {
            throw new IllegalArgumentException("拉取 WinCode 技能失败: " + error.getMessage(), error);
        } finally {
            gitCloneService.deleteTemp(clonedRoot);
        }

        triggerDgspaceReload();
        return new WincodeInstallResult(results);
    }

    public WincodeInstalledResponse listInstalledRemoteUrls(String userCode) {
        String safeUserCode = requireUserCode(userCode);
        LinkedHashSet<String> urls = new LinkedHashSet<>();
        collectRemoteUrls(dgspaceDoppelUserRoot(safeUserCode).resolve("shared").resolve("skills"), urls);
        collectRemoteUrls(dgspaceDoppelUserRoot(safeUserCode), urls);
        collectRemoteUrls(dgspaceAgentsRoot(), urls);
        return new WincodeInstalledResponse(List.copyOf(urls));
    }

    public WincodeBindingReport listBindings(String remoteUrl, String userCode) {
        String safeUserCode = requireUserCode(userCode);
        String normalizedUrl = remoteUrl == null ? "" : remoteUrl.trim();
        List<Map<String, Object>> users = new ArrayList<>();
        List<Map<String, Object>> avatars = new ArrayList<>();
        List<Map<String, Object>> appAgents = new ArrayList<>();

        scanBindings(dgspaceDoppelUserRoot(safeUserCode).resolve("shared").resolve("skills"), normalizedUrl,
                TARGET_USER, safeUserCode, null, users, avatars, appAgents);
        scanAvatarBindings(dgspaceDoppelUserRoot(safeUserCode), safeUserCode, normalizedUrl, avatars);
        scanAgentBindings(dgspaceAgentsRoot(), normalizedUrl, appAgents);

        return new WincodeBindingReport(normalizedUrl, users, avatars, appAgents);
    }

    private WincodeInstallItemResult deployTarget(
            String remoteUrl,
            WincodeInstallRequest request,
            String userCode,
            String skillCode,
            Path clonedRoot,
            WincodeTarget target
    ) {
        String type = normalizeType(target.type());
        String targetId = target.id();
        try {
            Path targetDir = resolveTargetDir(type, userCode, targetId, skillCode);
            validateTargetExists(type, userCode, targetId);
            gitCloneService.deployTo(clonedRoot, targetDir);
            alignSkillFrontmatterName(targetDir);
            writeSourceMarker(targetDir, remoteUrl, request.repoId(), request.skillCode());
            String packagePath = dgspaceRepoRoot.relativize(targetDir).toString().replace('\\', '/');
            return new WincodeInstallItemResult(remoteUrl, type, targetId, true, "已安装到本地 dgspace", packagePath);
        } catch (Exception error) {
            log.warn("WinCode 本地安装失败: type={}, id={}, skillCode={}", type, targetId, skillCode, error);
            return new WincodeInstallItemResult(
                    remoteUrl, type, targetId, false,
                    error.getMessage() != null ? error.getMessage() : "安装失败",
                    null
            );
        }
    }

    private void validateTargetExists(String type, String userCode, String targetId) {
        if (TARGET_USER.equals(type)) {
            return;
        }
        if (TARGET_APP_AGENT.equals(type)) {
            Path agentDir = dgspaceAgentsRoot().resolve(sanitizeId(targetId));
            if (!Files.isDirectory(agentDir)) {
                throw new IllegalArgumentException("本地智能体不存在: " + targetId);
            }
            return;
        }
        if (TARGET_AVATAR.equals(type)) {
            Path avatarDir = dgspaceDoppelUserRoot(userCode).resolve(sanitizeId(targetId));
            if (!Files.isDirectory(avatarDir)) {
                throw new IllegalArgumentException("本地分身不存在: " + targetId);
            }
        }
    }

    private Path resolveTargetDir(String type, String userCode, String targetId, String skillCode) {
        String safeCode = sanitizeSegment(skillCode);
        return switch (type) {
            case TARGET_USER -> dgspaceDoppelUserRoot(userCode)
                    .resolve("shared").resolve("skills").resolve(safeCode);
            case TARGET_APP_AGENT -> dgspaceAgentsRoot()
                    .resolve(sanitizeId(targetId)).resolve(".agent").resolve("skills").resolve(safeCode);
            case TARGET_AVATAR -> dgspaceDoppelUserRoot(userCode)
                    .resolve(sanitizeId(targetId)).resolve(".agent").resolve("skills").resolve(safeCode);
            default -> throw new IllegalArgumentException("不支持的绑定目标: " + type);
        };
    }

    private List<WincodeTarget> normalizeTargets(WincodeInstallRequest request, String userCode) {
        LinkedHashSet<String> deduped = new LinkedHashSet<>();
        List<WincodeTarget> targets = new ArrayList<>();
        if (request.targets() != null) {
            for (WincodeTarget target : request.targets()) {
                if (target == null || target.type() == null || target.type().isBlank()) {
                    continue;
                }
                String type = normalizeType(target.type());
                String id = TARGET_USER.equals(type) ? userCode : requireId(target.id(), type);
                String key = type + ":" + id;
                if (deduped.add(key)) {
                    targets.add(new WincodeTarget(type, id));
                }
            }
        }
        return targets;
    }

    private void validateMutex(List<WincodeTarget> targets, String userCode) {
        boolean hasUser = targets.stream().anyMatch(t -> TARGET_USER.equals(normalizeType(t.type())));
        boolean hasAvatar = targets.stream().anyMatch(t -> TARGET_AVATAR.equals(normalizeType(t.type())));
        if (hasUser && hasAvatar) {
            throw new IllegalArgumentException("用户与分身不能同时绑定同一 WinCode 技能");
        }
    }

    private void scanBindings(
            Path skillsRoot,
            String remoteUrl,
            String targetType,
            String userCode,
            String avatarId,
            List<Map<String, Object>> users,
            List<Map<String, Object>> avatars,
            List<Map<String, Object>> appAgents
    ) {
        if (!Files.isDirectory(skillsRoot)) {
            return;
        }
        try (var dirs = Files.list(skillsRoot)) {
            dirs.filter(Files::isDirectory).forEach(dir -> {
                String foundUrl = readRemoteUrl(dir);
                if (!remoteUrl.isBlank() && !remoteUrl.equals(foundUrl)) {
                    return;
                }
                if (foundUrl == null || foundUrl.isBlank()) {
                    return;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("skillCode", dir.getFileName().toString());
                row.put("packagePath", relativize(dir));
                switch (targetType) {
                    case TARGET_USER -> {
                        row.put("userCode", userCode);
                        users.add(row);
                    }
                    case TARGET_AVATAR -> {
                        if (avatarId != null) {
                            row.put("avatarCode", avatarId);
                            row.put("avatarInstanceId", avatarId);
                        }
                        avatars.add(row);
                    }
                    case TARGET_APP_AGENT -> {
                        if (avatarId != null) {
                            row.put("agentCode", avatarId);
                            row.put("appAgentId", avatarId);
                        }
                        appAgents.add(row);
                    }
                    default -> {
                    }
                }
            });
        } catch (IOException ignored) {
        }
    }

    private void scanAvatarBindings(Path userRoot, String userCode, String remoteUrl, List<Map<String, Object>> avatars) {
        if (!Files.isDirectory(userRoot)) {
            return;
        }
        try (var dirs = Files.list(userRoot)) {
            dirs.filter(Files::isDirectory)
                    .filter(p -> {
                        String n = p.getFileName().toString();
                        return !n.startsWith(".") && !"shared".equals(n);
                    })
                    .forEach(avatarDir -> {
                        String avatarId = avatarDir.getFileName().toString();
                        Path skillsRoot = avatarDir.resolve(".agent").resolve("skills");
                        List<Map<String, Object>> dummyUsers = new ArrayList<>();
                        List<Map<String, Object>> dummyAgents = new ArrayList<>();
                        scanBindings(skillsRoot, remoteUrl, TARGET_AVATAR, userCode, avatarId,
                                dummyUsers, avatars, dummyAgents);
                    });
        } catch (IOException ignored) {
        }
    }

    private void scanAgentBindings(Path agentsRoot, String remoteUrl, List<Map<String, Object>> appAgents) {
        if (!Files.isDirectory(agentsRoot)) {
            return;
        }
        try (var dirs = Files.list(agentsRoot)) {
            dirs.filter(Files::isDirectory)
                    .filter(p -> !p.getFileName().toString().startsWith("."))
                    .forEach(agentDir -> {
                        String agentId = agentDir.getFileName().toString();
                        Path skillsRoot = agentDir.resolve(".agent").resolve("skills");
                        List<Map<String, Object>> dummyUsers = new ArrayList<>();
                        List<Map<String, Object>> dummyAvatars = new ArrayList<>();
                        int before = appAgents.size();
                        scanBindings(skillsRoot, remoteUrl, TARGET_APP_AGENT, null, agentId,
                                dummyUsers, dummyAvatars, appAgents);
                        for (int i = before; i < appAgents.size(); i++) {
                            Map<String, Object> row = appAgents.get(i);
                            row.putIfAbsent("agentCode", agentId);
                            row.putIfAbsent("appAgentId", agentId);
                        }
                    });
        } catch (IOException ignored) {
        }
    }

    private void collectRemoteUrls(Path root, Set<String> urls) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (var walk = Files.walk(root)) {
            walk.filter(p -> SOURCE_FILE.equals(p.getFileName().toString()))
                    .forEach(marker -> {
                        String url = readRemoteUrl(marker.getParent());
                        if (url != null && !url.isBlank()) {
                            urls.add(url);
                        }
                    });
        } catch (IOException ignored) {
        }
    }

    private String readRemoteUrl(Path skillDir) {
        Path marker = skillDir.resolve(SOURCE_FILE);
        if (Files.isRegularFile(marker)) {
            try {
                Map<?, ?> data = objectMapper.readValue(Files.readString(marker), Map.class);
                Object url = data.get("remoteUrl");
                if (url != null && !String.valueOf(url).isBlank()) {
                    return String.valueOf(url).trim();
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private void writeSourceMarker(Path skillDir, String remoteUrl, String repoId, String catalogCode) throws IOException {
        Map<String, Object> marker = new LinkedHashMap<>();
        marker.put("remoteUrl", remoteUrl);
        if (repoId != null && !repoId.isBlank()) {
            marker.put("repoId", repoId.trim());
        }
        if (catalogCode != null && !catalogCode.isBlank()) {
            marker.put("catalogCode", catalogCode.trim());
        }
        marker.put("installedAt", Instant.now().toString());
        marker.put("importSource", "wincode-local");
        Files.writeString(skillDir.resolve(SOURCE_FILE), objectMapper.writeValueAsString(marker));
    }

    /**
     * 落盘目录名 = skillCode（catalog 优先）；与 agentrt {@code SkillFileParser} 要求一致。
     */
    private String resolveSkillCode(Path clonedRoot, String catalogCode) throws IOException {
        if (catalogCode != null && !catalogCode.isBlank()) {
            return sanitizeSegment(catalogCode.trim());
        }
        Path skillMd = clonedRoot.resolve("SKILL.md");
        if (Files.isRegularFile(skillMd)) {
            String content = Files.readString(skillMd);
            if (content.startsWith("---")) {
                int end = content.indexOf("---", 3);
                if (end > 0) {
                    for (String line : content.substring(3, end).split("\n")) {
                        String trimmed = line.trim();
                        if (trimmed.startsWith("name:")) {
                            return slugify(trimmed.substring("name:".length()).trim());
                        }
                    }
                }
            }
        }
        return slugify(clonedRoot.getFileName().toString());
    }

    /**
     * 将 SKILL.md frontmatter 的 {@code name} 改为与技能目录名一致，便于 runtime 加载。
     */
    private void alignSkillFrontmatterName(Path skillDir) throws IOException {
        Path skillMd = skillDir.resolve("SKILL.md");
        if (!Files.isRegularFile(skillMd)) {
            return;
        }
        String dirName = skillDir.getFileName().toString();
        String raw = Files.readString(skillMd);
        String aligned = alignSkillMdName(raw, dirName);
        if (!aligned.equals(raw)) {
            Files.writeString(skillMd, aligned);
            log.info("WinCode install aligned SKILL.md name to directory: {}", dirName);
        }
    }

    static String alignSkillMdName(String raw, String dirName) {
        if (dirName == null || dirName.isBlank()) {
            return raw;
        }
        if (!raw.startsWith("---")) {
            return "---\nname: " + dirName + "\n---\n\n" + raw;
        }
        int end = raw.indexOf("---", 3);
        if (end < 0) {
            return raw;
        }
        String inner = raw.substring(3, end);
        String body = raw.substring(end + 3);
        return "---" + patchFrontmatterName(inner, dirName) + "---" + body;
    }

    private static String patchFrontmatterName(String inner, String dirName) {
        String[] lines = inner.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        boolean found = false;
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                sb.append('\n');
            }
            if (lines[i].trim().startsWith("name:")) {
                sb.append("name: ").append(dirName);
                found = true;
            } else {
                sb.append(lines[i]);
            }
        }
        if (found) {
            return sb.toString();
        }
        if (inner.startsWith("\n")) {
            return "\nname: " + dirName + inner;
        }
        return "\nname: " + dirName + "\n" + inner;
    }

    private String relativize(Path absolute) {
        try {
            return dgspaceRepoRoot.relativize(absolute.toAbsolutePath().normalize())
                    .toString().replace('\\', '/');
        } catch (Exception error) {
            return absolute.toString();
        }
    }

    private void triggerDgspaceReload() {
        try {
            DgspaceService svc = DgspaceService.current();
            if (svc != null) {
                svc.reload();
            }
        } catch (Exception e) {
            log.warn("agentrt dgspace reload failed: {}", e.getMessage());
        }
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

    private static String requireUserCode(String userCode) {
        if (userCode == null || userCode.isBlank()) {
            throw new IllegalArgumentException("缺少 userCode");
        }
        return sanitizeId(userCode.trim());
    }

    private static String requireId(String id, String type) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("请选择绑定目标: " + type);
        }
        return sanitizeId(id.trim());
    }

    private static String sanitizeId(String raw) {
        if (raw.contains("..") || raw.contains("/") || raw.contains("\\")) {
            throw new IllegalArgumentException("非法 id: " + raw);
        }
        return raw;
    }

    private static String sanitizeSegment(String raw) {
        String normalized = raw == null ? "" : raw.trim();
        if (normalized.isBlank()) {
            return "wincode-skill";
        }
        String safe = normalized.replaceAll("[\\\\/:*?\"<>|]", "_");
        return safe.isBlank() ? "wincode-skill" : safe;
    }

    private static String normalizeType(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
    }

    private static String defaultText(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String slugify(String raw) {
        if (raw == null || raw.isBlank()) {
            return "wincode-skill";
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9._-]+", "-")
                .replaceAll("-{2,}", "-")
                .replaceAll("^-|-$", "");
        return normalized.isBlank() ? "wincode-skill" : normalized;
    }
}
