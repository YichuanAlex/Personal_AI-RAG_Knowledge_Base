package com.winning.ihs.agentic.modules.dgspace;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.FileVisitResult;
import java.nio.file.SimpleFileVisitor;
import java.util.*;

/**
 * 本地数字空间列表 — 扫描 dgspace/agents 与 dgspace/doppel/{user}，
 * 返回智能体/分身清单及「来自中心 / 本地创建」标记（.agent/.synced-from）。
 */
@RestController
@RequestMapping("/api/dgspace-local")
public class DgspaceLocalController {

    private static final Logger log = LoggerFactory.getLogger(DgspaceLocalController.class);

    private final GitDspaceSyncProperties props;
    private final Path dgspaceRepoRoot;
    private final DgspaceLocalSkillService skillService;
    private final DgspaceLocalWincodeService wincodeService;
    private final DgspaceLocalAgentConfigService agentConfigService;
    private final DgspaceLocalResourceService resourceService;

    public DgspaceLocalController(GitDspaceSyncProperties props,
                                  DgspaceLocalSkillService skillService,
                                  DgspaceLocalWincodeService wincodeService,
                                  DgspaceLocalAgentConfigService agentConfigService,
                                  DgspaceLocalResourceService resourceService,
                                  @Value("${agentrt.dgspace.repo-root:./dgspace}") String dgspaceRepoRoot) {
        this.props = props;
        this.skillService = skillService;
        this.wincodeService = wincodeService;
        this.agentConfigService = agentConfigService;
        this.resourceService = resourceService;
        this.dgspaceRepoRoot = Path.of(dgspaceRepoRoot).toAbsolutePath().normalize();
    }

    public record LocalItem(
            String id,
            String name,
            String description,
            String kind,
            boolean syncedFromCenter,
            Map<String, Object> sourceInfo,
            /** agent.md 中的 instance_id — 与 agentrt /agent 的 name 对齐 */
            String instanceId
    ) {}

    @GetMapping("/list")
    public ApiResponse<List<LocalItem>> list(@RequestParam(required = false) String userCode) {
        List<LocalItem> items = new ArrayList<>();
        items.addAll(scanKind("agent", dgspaceAgentsRoot(), null));
        if (userCode != null && !userCode.isBlank()) {
            items.addAll(scanKind("avatar", dgspaceDoppelUserRoot(userCode), userCode));
        } else {
            // 未传 userCode 时扫描所有 doppel 用户
            Path doppelRoot = dgspaceRoot().resolve(props.getUser().getLocal());
            if (Files.isDirectory(doppelRoot)) {
                try (var users = Files.list(doppelRoot)) {
                    users.filter(Files::isDirectory)
                            .filter(p -> !p.getFileName().toString().startsWith("."))
                            .forEach(userDir -> items.addAll(
                                    scanKind("avatar", userDir, userDir.getFileName().toString())));
                } catch (Exception e) {
                    log.warn("Scan doppel users failed: {}", e.getMessage());
                }
            }
        }
        return ApiResponse.ok(items);
    }

    @GetMapping("/skills")
    public ApiResponse<List<DgspaceLocalSkillService.LocalSkillItem>> skills(
            @RequestParam(required = false) String userCode) {
        return ApiResponse.ok(skillService.listSkills(userCode));
    }

    @GetMapping("/skills/detail")
    public ApiResponse<DgspaceLocalSkillService.LocalSkillDetail> skillDetail(
            @RequestParam String directory,
            @RequestParam(required = false) String userCode) {
        DgspaceLocalSkillService.LocalSkillDetail detail = skillService.getSkillDetail(directory, userCode);
        if (detail == null) {
            return ApiResponse.fail("技能不存在或路径无效");
        }
        return ApiResponse.ok(detail);
    }

    /** 读取本地智能体/分身配置（物料库 .agent 目录）。 */
    @GetMapping("/agent-config")
    public ApiResponse<DgspaceLocalAgentConfigService.AgentConfigDetail> agentConfig(
            @RequestParam String kind,
            @RequestParam String id,
            @RequestParam(required = false) String userCode) {
        DgspaceLocalAgentConfigService.AgentConfigDetail detail = agentConfigService.getConfig(kind, id, userCode);
        if (detail == null) {
            return ApiResponse.fail("配置不存在或路径无效");
        }
        return ApiResponse.ok(detail);
    }

    /** 保存本地智能体/分身配置到物料库文件。 */
    @PutMapping("/agent-config")
    public ApiResponse<Map<String, Object>> saveAgentConfig(
            @RequestBody DgspaceLocalAgentConfigService.AgentConfigSaveRequest request) {
        try {
            agentConfigService.saveConfig(request);
            boolean reloaded = triggerDgspaceReload();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("saved", true);
            data.put("reloaded", reloaded);
            return ApiResponse.ok("配置已保存", data);
        } catch (IllegalArgumentException error) {
            return ApiResponse.fail(error.getMessage());
        } catch (Exception error) {
            log.warn("Save agent config failed: {}", error.getMessage());
            return ApiResponse.fail("保存失败: " + error.getMessage());
        }
    }

    /** 资源池 catalog — 已绑定 + 可绑定列表。 */
    @GetMapping("/resource-catalog")
    public ApiResponse<DgspaceLocalResourceService.ResourceCatalog> resourceCatalog(
            @RequestParam String kind,
            @RequestParam String id,
            @RequestParam String resourceType,
            @RequestParam(required = false) String userCode) {
        try {
            return ApiResponse.ok(resourceService.listCatalog(kind, id, userCode, resourceType));
        } catch (IllegalArgumentException error) {
            return ApiResponse.fail(error.getMessage());
        } catch (Exception error) {
            log.warn("List resource catalog failed: {}", error.getMessage());
            return ApiResponse.fail("加载资源列表失败: " + error.getMessage());
        }
    }

    /** 绑定资源 — 从资源池拷贝到 .agent 目录。 */
    @PostMapping("/resource-bind")
    public ApiResponse<Map<String, Object>> bindResource(
            @RequestBody DgspaceLocalResourceService.ResourceBindRequest request) {
        try {
            List<String> bound = resourceService.bindResource(request);
            boolean reloaded = triggerDgspaceReload();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("bound", bound);
            data.put("reloaded", reloaded);
            return ApiResponse.ok("绑定成功", data);
        } catch (IllegalArgumentException error) {
            return ApiResponse.fail(error.getMessage());
        } catch (Exception error) {
            log.warn("Bind resource failed: {}", error.getMessage());
            return ApiResponse.fail("绑定失败: " + error.getMessage());
        }
    }

    /** 解绑资源 — 删除 .agent 下对应目录/文件。 */
    @DeleteMapping("/resource-unbind")
    public ApiResponse<Map<String, Object>> unbindResource(
            @RequestParam String kind,
            @RequestParam String id,
            @RequestParam String resourceType,
            @RequestParam String name,
            @RequestParam(required = false) String userCode) {
        try {
            List<String> bound = resourceService.unbindResource(
                    new DgspaceLocalResourceService.ResourceUnbindRequest(kind, id, userCode, resourceType, name));
            boolean reloaded = triggerDgspaceReload();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("bound", bound);
            data.put("reloaded", reloaded);
            return ApiResponse.ok("解绑成功", data);
        } catch (IllegalArgumentException error) {
            return ApiResponse.fail(error.getMessage());
        } catch (Exception error) {
            log.warn("Unbind resource failed: {}", error.getMessage());
            return ApiResponse.fail("解绑失败: " + error.getMessage());
        }
    }

    /** 上传分身头像 — 写入 .agent/person/avatar.* 并更新 agent.md appearance。 */
    @PostMapping("/agent-config/avatar")
    public ApiResponse<DgspaceLocalResourceService.AvatarUploadResult> uploadAvatar(
            @RequestParam String kind,
            @RequestParam String id,
            @RequestParam(required = false) String userCode,
            @RequestPart("file") MultipartFile file) {
        try {
            DgspaceLocalResourceService.AvatarUploadResult result =
                    resourceService.uploadAvatar(kind, id, userCode, file);
            triggerDgspaceReload();
            return ApiResponse.ok("头像已上传", result);
        } catch (IllegalArgumentException error) {
            return ApiResponse.fail(error.getMessage());
        } catch (Exception error) {
            log.warn("Upload avatar failed: {}", error.getMessage());
            return ApiResponse.fail("上传失败: " + error.getMessage());
        }
    }

    /** WinCode 技能本地安装 — 仅落盘 zhaohuan_dgspace，不写库、不同步 Git。 */
    @PostMapping("/wincode/install")
    public ApiResponse<DgspaceLocalWincodeService.WincodeInstallResult> installWincodeSkill(
            @RequestParam String userCode,
            @RequestBody DgspaceLocalWincodeService.WincodeInstallRequest request) {
        try {
            DgspaceLocalWincodeService.WincodeInstallResult result = wincodeService.install(request, userCode);
            long ok = result.results().stream().filter(DgspaceLocalWincodeService.WincodeInstallItemResult::success).count();
            long total = result.results().size();
            String message = ok == total
                    ? "WinCode 技能已安装到本地（" + ok + "/" + total + "）"
                    : "WinCode 技能部分安装成功（" + ok + "/" + total + "）";
            return ApiResponse.ok(message, result);
        } catch (IllegalArgumentException error) {
            return ApiResponse.fail(error.getMessage());
        }
    }

    /** 扫描本地 dgspace 中已安装的 WinCode remoteUrl。 */
    @GetMapping("/wincode/installed")
    public ApiResponse<DgspaceLocalWincodeService.WincodeInstalledResponse> installedWincodeSkills(
            @RequestParam String userCode) {
        return ApiResponse.ok(wincodeService.listInstalledRemoteUrls(userCode));
    }

    /** 查询 WinCode 技能在本地 dgspace 各载体上的安装情况。 */
    @GetMapping("/wincode/bindings")
    public ApiResponse<DgspaceLocalWincodeService.WincodeBindingReport> wincodeBindings(
            @RequestParam String userCode,
            @RequestParam String remoteUrl) {
        return ApiResponse.ok(wincodeService.listBindings(remoteUrl, userCode));
    }

    public record SyncedCodes(Set<String> codes, Set<String> avatarCodes) {}

    @GetMapping("/synced-codes")
    public ApiResponse<SyncedCodes> syncedCodes(@RequestParam(required = false) String userCode) {
        Set<String> agentCodes = new LinkedHashSet<>();
        Set<String> avatarCodes = new LinkedHashSet<>();
        collectSynced(dgspaceAgentsRoot(), agentCodes);
        if (userCode != null && !userCode.isBlank()) {
            collectSynced(dgspaceDoppelUserRoot(userCode), avatarCodes);
        } else {
            Path doppelRoot = dgspaceRoot().resolve(props.getUser().getLocal());
            if (Files.isDirectory(doppelRoot)) {
                try (var users = Files.list(doppelRoot)) {
                    users.filter(Files::isDirectory)
                            .filter(p -> !p.getFileName().toString().startsWith("."))
                            .forEach(userDir -> collectSynced(userDir, avatarCodes));
                } catch (Exception ignored) {}
            }
        }
        return ApiResponse.ok(new SyncedCodes(agentCodes, avatarCodes));
    }

    /**
     * 删除本地创建的 agent/avatar 目录（仅允许删除本地创建的，拒绝删除带 .synced-from 标记的中心召唤项）。
     * 删除后触发 agentrt dgspace 热加载。
     */
    @DeleteMapping("/delete")
    public ApiResponse<Map<String, Object>> delete(
            @RequestParam String kind,
            @RequestParam String id,
            @RequestParam(required = false) String userCode) {
        String safeId = sanitizeId(id);
        if (safeId == null) {
            return ApiResponse.fail("非法的 id");
        }
        Path target;
        if ("avatar".equalsIgnoreCase(kind)) {
            if (userCode == null || userCode.isBlank()) {
                return ApiResponse.fail("删除分身需要 userCode");
            }
            String safeUser = sanitizeId(userCode);
            if (safeUser == null) {
                return ApiResponse.fail("非法的 userCode");
            }
            target = dgspaceDoppelUserRoot(safeUser).resolve(safeId);
        } else if ("agent".equalsIgnoreCase(kind)) {
            target = dgspaceAgentsRoot().resolve(safeId);
        } else {
            return ApiResponse.fail("不支持的 kind: " + kind);
        }

        // 路径必须在 dgspace 根目录内，防止越界删除
        Path normalized = target.toAbsolutePath().normalize();
        if (!normalized.startsWith(dgspaceRepoRoot.toAbsolutePath())) {
            return ApiResponse.fail("路径越界，拒绝删除");
        }
        if (!Files.isDirectory(normalized)) {
            return ApiResponse.fail("目录不存在: " + safeId);
        }
        // 拒绝删除中心召唤过来的（带 .synced-from 标记）
        if (Files.exists(normalized.resolve(".agent/.synced-from"))) {
            return ApiResponse.fail("该智能体/分身来自中心召唤，不能删除");
        }
        try {
            deleteRecursive(normalized);
        } catch (Exception e) {
            log.warn("Delete {} failed: {}", normalized, e.getMessage());
            return ApiResponse.fail("删除失败: " + e.getMessage());
        }
        boolean reloaded = triggerDgspaceReload();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deleted", true);
        data.put("path", normalized.toString());
        data.put("reloaded", reloaded);
        return ApiResponse.ok(data);
    }

    private String sanitizeId(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty() || s.contains("..") || s.contains("/") || s.contains("\\") || s.startsWith(".")) {
            return null;
        }
        return s;
    }

    private boolean triggerDgspaceReload() {
        try {
            DgspaceService svc = DgspaceService.current();
            if (svc == null) return false;
            svc.reload();
            return true;
        } catch (Exception e) {
            log.warn("agentrt dgspace reload failed: {}", e.getMessage());
            return false;
        }
    }

    private static void deleteRecursive(Path path) throws java.io.IOException {
        Files.walkFileTree(path, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws java.io.IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }
            @Override
            public FileVisitResult postVisitDirectory(Path dir, java.io.IOException exc) throws java.io.IOException {
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private List<LocalItem> scanKind(String kind, Path root, String userCode) {
        List<LocalItem> items = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return items;
        }
        try (var dirs = Files.list(root)) {
            dirs.filter(Files::isDirectory)
                    .filter(p -> {
                        String n = p.getFileName().toString();
                        return !n.startsWith(".") && !n.equals("shared");
                    })
                    .forEach(dir -> items.add(buildItem(dir, kind)));
        } catch (Exception e) {
            log.warn("Scan {} under {} failed: {}", kind, root, e.getMessage());
        }
        return items;
    }

    private LocalItem buildItem(Path dir, String kind) {
        String id = dir.getFileName().toString();
        String name = id;
        String description = null;
        String instanceId = null;
        Path agentMd = resolveAgentMd(dir);
        if (agentMd != null) {
            try {
                String content = Files.readString(agentMd);
                String[] parsed = parseNameAndDesc(content, id);
                name = parsed[0];
                description = parsed[1];
                instanceId = parseInstanceId(content);
            } catch (Exception ignored) {}
        }
        Path marker = dir.resolve(".agent/.synced-from");
        boolean synced = Files.exists(marker);
        Map<String, Object> sourceInfo = null;
        if (synced) {
            try {
                sourceInfo = parseSimpleJson(Files.readString(marker));
            } catch (Exception ignored) {}
        }
        return new LocalItem(id, name, description, kind, synced, sourceInfo, instanceId);
    }

    private void collectSynced(Path root, Set<String> codes) {
        if (!Files.isDirectory(root)) return;
        try (var dirs = Files.list(root)) {
            dirs.filter(Files::isDirectory)
                    .filter(p -> {
                        String n = p.getFileName().toString();
                        return !n.startsWith(".") && !n.equals("shared");
                    })
                    .filter(p -> Files.exists(p.resolve(".agent/.synced-from")))
                    .forEach(p -> codes.add(p.getFileName().toString()));
        } catch (Exception ignored) {}
    }

    private Path resolveAgentMd(Path agentDir) {
        Path agent = agentDir.resolve(".agent");
        if (!Files.isDirectory(agent)) return null;
        Path standard = agent.resolve("agent.md");
        if (Files.exists(standard)) return standard;
        try (var files = Files.list(agent)) {
            return files.filter(p -> p.toString().endsWith(".md") && !p.getFileName().toString().equals(".synced-from.md"))
                    .findFirst().orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    private static String parseInstanceId(String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        String frontmatter = content;
        if (content.startsWith("---")) {
            int end = content.indexOf("---", 3);
            if (end > 0) {
                frontmatter = content.substring(3, end);
            }
        }
        for (String line : frontmatter.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("instance_id:")) {
                String raw = trimmed.substring("instance_id:".length()).trim();
                return unquoteYamlScalar(raw);
            }
            if (trimmed.startsWith("instanceId:")) {
                String raw = trimmed.substring("instanceId:".length()).trim();
                return unquoteYamlScalar(raw);
            }
        }
        return null;
    }

    private static String unquoteYamlScalar(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if ((value.startsWith("\"") && value.endsWith("\""))
                || (value.startsWith("'") && value.endsWith("'"))) {
            value = value.substring(1, value.length() - 1);
        }
        return value.isBlank() ? null : value;
    }

    private String[] parseNameAndDesc(String content, String fallback) {
        String name = fallback;
        String desc = null;
        String frontmatter = content;
        if (content.startsWith("---")) {
            int end = content.indexOf("---", 3);
            if (end > 0) frontmatter = content.substring(3, end);
        }
        for (String line : frontmatter.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("display_name:")) {
                name = trimmed.substring("display_name:".length()).trim();
            } else if (trimmed.startsWith("name:") && name.equals(fallback)) {
                name = trimmed.substring("name:".length()).trim();
            } else if (trimmed.startsWith("description:")) {
                desc = trimmed.substring("description:".length()).trim();
            }
        }
        return new String[]{name, desc};
    }

    private Map<String, Object> parseSimpleJson(String json) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (json == null || json.isBlank()) return result;
        String body = json.trim();
        if (body.startsWith("{") && body.endsWith("}")) {
            body = body.substring(1, body.length() - 1);
        }
        for (String pair : body.split(",")) {
            int idx = pair.indexOf(':');
            if (idx < 0) continue;
            String key = pair.substring(0, idx).trim().replace("\"", "");
            String value = pair.substring(idx + 1).trim();
            if (value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length() - 1).replace("\\\"", "\"");
            } else if (value.equals("null")) {
                value = null;
            }
            result.put(key, value);
        }
        return result;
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
