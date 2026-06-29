package com.winning.ihs.agentic.sync;

import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import com.winning.ihs.agentrt.asset.agent.AgentFileParser;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.A2uiPolicy;
import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;
import com.winning.ihs.agentrt.asset.space.GitCommandRunner;
import com.winning.ihs.agentrt.asset.space.UserCodeResolver;
import com.winning.ihs.agentrt.core.config.AvatarAuthConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** 同步 agents / system / 用户 doppel 仓到 git_dspace/，并支持把单个 agent/avatar 从 git_dspace 复制到 dgspace。 */
@Service
public class GitDspaceSyncService {

    private static final Logger log = LoggerFactory.getLogger(GitDspaceSyncService.class);
    private static final AgentFileParser AGENT_FILE_PARSER = new AgentFileParser();

    private final GitDspaceSyncProperties props;
    private final Path dgspaceRepoRoot;
    private final AtomicBoolean platformSyncing = new AtomicBoolean(false);
    private final Map<String, Object> userLocks = new ConcurrentHashMap<>();

    public GitDspaceSyncService(GitDspaceSyncProperties props,
                                @Value("${agentrt.dgspace.repo-root:./dgspace}") String dgspaceRepoRoot) {
        this.props = props;
        this.dgspaceRepoRoot = Paths.get(dgspaceRepoRoot).toAbsolutePath().normalize();
    }

    public Path workspaceRoot() {
        Path configured = Path.of(props.getDir());
        if (configured.isAbsolute()) {
            return configured.normalize();
        }
        Path runningDir = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path parent = runningDir.getParent();
        if (parent == null) {
            parent = runningDir;
        }
        return parent.resolve(configured).normalize();
    }

    public Path dgspaceRepoRoot() {
        return dgspaceRepoRoot;
    }

    // ── Git clone/pull 同步（启动 + 定时） ──

    /** 仅同步 agents / system（启动与定时任务）。 */
    public void syncPlatformRepos() {
        if (!props.isEnabled()) {
            log.debug("Git dspace sync disabled");
            return;
        }
        if (!platformSyncing.compareAndSet(false, true)) {
            log.debug("Git dspace platform sync already running, skip");
            return;
        }
        try {
            Path root = workspaceRoot();
            Files.createDirectories(root);
            log.info("Git dspace platform sync started: {}", root);

            AvatarAuthConfig auth = buildAuth();
            syncRepo("agents", props.agentsUrl(), root.resolve(props.getAgents().getLocal()), auth);
            syncRepo("system", props.systemUrl(), root.resolve(props.getSystem().getLocal()), auth);

            log.info("Git dspace platform sync finished: {}", root);
        } catch (Exception e) {
            log.warn("Git dspace platform sync failed: {}", e.getMessage());
        } finally {
            platformSyncing.set(false);
        }
    }

    /** 同步指定 userCode 的 doppel 仓（前端注册后触发）。 */
    public void syncUserRepo(String userCode) {
        if (!props.isEnabled()) {
            return;
        }
        if (userCode == null || userCode.isBlank()) {
            return;
        }
        String code = userCode.trim();
        Object lock = userLocks.computeIfAbsent(code, k -> new Object());
        synchronized (lock) {
            try {
                Path root = workspaceRoot();
                Files.createDirectories(root);
                log.info("Git dspace user sync started: userCode={}", code);

                AvatarAuthConfig auth = buildAuth();
                Path userLocal = root.resolve(props.getUser().getLocal()).resolve(code);
                syncRepo("user-" + code, props.userUrl(code), userLocal, auth);

                log.info("Git dspace user sync finished: userCode={}", code);
            } catch (Exception e) {
                log.warn("Git dspace user sync failed ({}): {}", code, e.getMessage());
            } finally {
                userLocks.remove(code);
            }
        }
    }

    // ── 单个 agent/avatar 从 git_dspace 复制到 dgspace ──

    /** 同步结果。 */
    public static class SyncResult {
        public final boolean synced;
        public final String localPath;
        public final String matchedBy;
        public final List<String> resourcesCopied;

        public SyncResult(boolean synced, String localPath, String matchedBy, List<String> resourcesCopied) {
            this.synced = synced;
            this.localPath = localPath;
            this.matchedBy = matchedBy;
            this.resourcesCopied = resourcesCopied;
        }
    }

    /** 把 git_dspace/agents/{code|name}/ 复制到 dgspace/agents/{code}/，并关联复制 system 资源。 */
    public SyncResult syncAgent(String code, String name, Bindings bindings) throws Exception {
        Path gitAgentsRoot = workspaceRoot().resolve(props.getAgents().getLocal());
        ResolvedDir resolved = resolveBundleDir(gitAgentsRoot, code, name);
        if (resolved == null) {
            log.warn("syncAgent: agent dir not found in git_dspace for code={}, name={}", code, name);
            return new SyncResult(false, null, null, List.of());
        }

        String targetId = normalize(code, resolved);
        Path targetDir = dgspaceRepoRoot.resolve(props.getAgents().getLocal()).resolve(targetId);
        List<String> copied = new ArrayList<>();
        Bindings effectiveBindings = mergeBindings(bindings, resolved.dir);
        copyBundle(resolved.dir, targetDir, copied);
        copySystemResources(effectiveBindings, copied);
        writeSyncedMarker(targetDir, resolved.matchedBy, "agents/" + targetId);

        log.info("syncAgent done: {} -> {} (matchedBy={}, resources={})",
                resolved.dir, targetDir, resolved.matchedBy, copied.size());
        return new SyncResult(true, targetDir.toString(), resolved.matchedBy, copied);
    }

    /** 把 git_dspace/doppel/{userCode}/{code|name}/ 复制到 dgspace/doppel/{userCode}/{code}/。 */
    public SyncResult syncAvatar(String code, String name, String userCode, Bindings bindings) throws Exception {
        Path gitDoppelUserRoot = workspaceRoot().resolve(props.getUser().getLocal()).resolve(userCode);
        ResolvedDir resolved = resolveBundleDir(gitDoppelUserRoot, code, name);
        if (resolved == null) {
            log.warn("syncAvatar: avatar dir not found for userCode={}, code={}, name={}", userCode, code, name);
            return new SyncResult(false, null, null, List.of());
        }

        String targetId = normalize(code, resolved);
        Path targetDir = dgspaceRepoRoot.resolve(props.getUser().getLocal()).resolve(userCode).resolve(targetId);
        List<String> copied = new ArrayList<>();
        Bindings effectiveBindings = mergeBindings(bindings, resolved.dir);
        copyBundle(resolved.dir, targetDir, copied);
        copySystemResources(effectiveBindings, copied);
        writeSyncedMarker(targetDir, resolved.matchedBy, "doppel/" + userCode + "/" + targetId);

        log.info("syncAvatar done: {} -> {} (matchedBy={}, resources={})",
                resolved.dir, targetDir, resolved.matchedBy, copied.size());
        return new SyncResult(true, targetDir.toString(), resolved.matchedBy, copied);
    }

    /** 写入 doppel/{userCode}/.avatar-health，供 AgentRT 将 numeric userId 映射到 userCode。 */
    public void writeDoppelUserHealth(String userCode, String userId) {
        if (userCode == null || userCode.isBlank() || userId == null || userId.isBlank()) {
            return;
        }
        Path userRoot = dgspaceRepoRoot.resolve(props.getUser().getLocal()).resolve(userCode.trim());
        UserCodeResolver.writeRepoHealth(userRoot, userId.trim());
    }

    /** 绑定资源（来自 8087，前端透传）。 */
    public static class Bindings {
        public List<ItemRef> skills = new ArrayList<>();
        public List<ItemRef> tools = new ArrayList<>();
        public List<ItemRef> mcp = new ArrayList<>();
        public List<ItemRef> a2ui = new ArrayList<>();

        public static Bindings of(List<ItemRef> skills, List<ItemRef> tools,
                                  List<ItemRef> mcp, List<ItemRef> a2ui) {
            Bindings b = new Bindings();
            if (skills != null) b.skills = skills;
            if (tools != null) b.tools = tools;
            if (mcp != null) b.mcp = mcp;
            if (a2ui != null) b.a2ui = a2ui;
            return b;
        }
    }

    public static class ItemRef {
        public final String code;
        public ItemRef(String code) { this.code = code; }
    }

    private record ResolvedDir(Path dir, String matchedBy) {}

    private ResolvedDir resolveBundleDir(Path parentRoot, String code, String name) {
        if (code != null && !code.isBlank()) {
            Path byCode = parentRoot.resolve(code.trim());
            if (Files.isDirectory(byCode)) {
                return new ResolvedDir(byCode, "code");
            }
        }
        if (name != null && !name.isBlank()) {
            Path byName = parentRoot.resolve(name.trim());
            if (Files.isDirectory(byName)) {
                return new ResolvedDir(byName, "name");
            }
        }
        return null;
    }

    private static String normalize(String code, ResolvedDir resolved) {
        if (code != null && !code.isBlank()) {
            return code.trim();
        }
        return resolved.dir.getFileName().toString();
    }

    private void copyBundle(Path source, Path target, List<String> copied) throws IOException {
        if (Files.exists(target)) {
            deleteRecursive(target);
        }
        Files.createDirectories(target.getParent());
        copyRecursive(source, target);
        copied.add("bundle:" + target.getFileName());
    }

    private void copySystemResources(Bindings bindings, List<String> copied) throws IOException {
        if (bindings == null) return;
        Path gitSystem = workspaceRoot().resolve(props.getSystem().getLocal());
        Path dgspaceSystem = dgspaceRepoRoot.resolve(props.getSystem().getLocal());

        for (ItemRef ref : bindings.skills) {
            copySystemDir(gitSystem.resolve("skills/" + ref.code), dgspaceSystem.resolve("skills/" + ref.code), copied, "skill:" + ref.code);
        }
        for (ItemRef ref : bindings.tools) {
            copySystemDir(gitSystem.resolve("tools/" + ref.code), dgspaceSystem.resolve("tools/" + ref.code), copied, "tool:" + ref.code);
        }
        for (ItemRef ref : bindings.a2ui) {
            copySystemA2ui(gitSystem, dgspaceSystem, ref.code, copied);
        }
        if (!bindings.mcp.isEmpty()) {
            copySystemMcp(gitSystem, dgspaceSystem, copied);
        }
    }

    /** 合并前端透传绑定与 git 源 bundle agent.md 中解析出的 system 资源。 */
    private Bindings mergeBindings(Bindings request, Path sourceBundleDir) {
        Bindings fromBundle = resolveSystemBindingsFromAgentMd(sourceBundleDir);
        return Bindings.of(
                mergeRefs(fromBundle.skills, request != null ? request.skills : null),
                mergeRefs(fromBundle.tools, request != null ? request.tools : null),
                mergeRefs(fromBundle.mcp, request != null ? request.mcp : null),
                mergeRefs(fromBundle.a2ui, request != null ? request.a2ui : null));
    }

    private static List<ItemRef> mergeRefs(List<ItemRef> base, List<ItemRef> override) {
        LinkedHashMap<String, ItemRef> merged = new LinkedHashMap<>();
        if (base != null) {
            for (ItemRef ref : base) {
                addRef(merged, ref);
            }
        }
        if (override != null) {
            for (ItemRef ref : override) {
                addRef(merged, ref);
            }
        }
        return new ArrayList<>(merged.values());
    }

    private static void addRef(LinkedHashMap<String, ItemRef> merged, ItemRef ref) {
        if (ref == null || ref.code == null || ref.code.isBlank()) {
            return;
        }
        merged.put(ref.code.trim(), new ItemRef(ref.code.trim()));
    }

    private Bindings resolveSystemBindingsFromAgentMd(Path sourceBundleDir) {
        Path agentMd = sourceBundleDir.resolve(".agent/agent.md");
        if (!Files.isRegularFile(agentMd)) {
            return Bindings.of(null, null, null, null);
        }
        try {
            AgentInfo info = AGENT_FILE_PARSER.parseAgentMd(
                    sourceBundleDir.getFileName().toString(),
                    Files.readString(agentMd));
            Path gitSystem = workspaceRoot().resolve(props.getSystem().getLocal());
            List<ItemRef> skills = resolveExistingSystemSkills(info.getSkills(), gitSystem);
            List<ItemRef> tools = resolveExistingSystemTools(info.getTools(), gitSystem);
            List<ItemRef> a2ui = resolveExistingSystemA2ui(info.getA2ui(), gitSystem);
            List<ItemRef> mcp = resolveSystemMcpBindings(info.getMcp(), gitSystem);
            return Bindings.of(skills, tools, mcp, a2ui);
        } catch (Exception e) {
            log.warn("Resolve system bindings from agent.md failed ({}): {}",
                    sourceBundleDir, e.getMessage());
            return Bindings.of(null, null, null, null);
        }
    }

    private static List<ItemRef> resolveExistingSystemSkills(SkillsPolicy policy, Path gitSystem) {
        if (policy == null || policy.getAllow() == null) {
            return List.of();
        }
        List<ItemRef> refs = new ArrayList<>();
        for (String code : policy.getAllow()) {
            if (code == null || code.isBlank()) {
                continue;
            }
            String trimmed = code.trim();
            if (Files.isDirectory(gitSystem.resolve("skills").resolve(trimmed))) {
                refs.add(new ItemRef(trimmed));
            }
        }
        return refs;
    }

    private static List<ItemRef> resolveExistingSystemTools(ToolsPolicy policy, Path gitSystem) {
        if (policy == null || policy.getAllow() == null) {
            return List.of();
        }
        List<ItemRef> refs = new ArrayList<>();
        for (String code : policy.getAllow()) {
            if (code == null || code.isBlank()) {
                continue;
            }
            String trimmed = code.trim();
            if (Files.isDirectory(gitSystem.resolve("tools").resolve(trimmed))) {
                refs.add(new ItemRef(trimmed));
            }
        }
        return refs;
    }

    private static List<ItemRef> resolveExistingSystemA2ui(A2uiPolicy policy, Path gitSystem) {
        if (policy == null || policy.getAllow() == null) {
            return List.of();
        }
        List<ItemRef> refs = new ArrayList<>();
        for (String code : policy.getAllow()) {
            if (code == null || code.isBlank()) {
                continue;
            }
            String trimmed = code.trim();
            if (systemA2uiExists(gitSystem, trimmed)) {
                refs.add(new ItemRef(trimmed));
            }
        }
        return refs;
    }

    private static List<ItemRef> resolveSystemMcpBindings(McpPolicy policy, Path gitSystem) {
        if (policy == null || policy.getAllow() == null || policy.getAllow().isEmpty()) {
            return List.of();
        }
        if (!Files.isDirectory(gitSystem.resolve("mcp"))) {
            return List.of();
        }
        return List.of(new ItemRef("system"));
    }

    private static boolean systemA2uiExists(Path gitSystem, String code) {
        Path a2uiRoot = gitSystem.resolve("a2ui");
        return Files.exists(a2uiRoot.resolve(code + ".json"))
                || Files.isDirectory(a2uiRoot.resolve(code))
                || Files.isRegularFile(a2uiRoot.resolve(code));
    }

    private void copySystemA2ui(Path gitSystem, Path dgspaceSystem, String code, List<String> copied)
            throws IOException {
        Path a2uiRoot = gitSystem.resolve("a2ui");
        Path srcFile = a2uiRoot.resolve(code + ".json");
        if (!Files.exists(srcFile)) {
            srcFile = a2uiRoot.resolve(code);
        }
        if (!Files.exists(srcFile)) {
            return;
        }
        Files.createDirectories(dgspaceSystem.resolve("a2ui"));
        Path dst = dgspaceSystem.resolve("a2ui").resolve(srcFile.getFileName());
        if (Files.isDirectory(srcFile)) {
            copySystemDir(srcFile, dst, copied, "a2ui:" + code);
            return;
        }
        Files.copy(srcFile, dst, StandardCopyOption.REPLACE_EXISTING);
        copied.add("a2ui:" + code);
    }

    private void copySystemMcp(Path gitSystem, Path dgspaceSystem, List<String> copied) throws IOException {
        Path srcMcp = gitSystem.resolve("mcp");
        if (!Files.isDirectory(srcMcp)) {
            return;
        }
        Path dstMcp = dgspaceSystem.resolve("mcp");
        if (!Files.exists(dstMcp)) {
            Files.createDirectories(dstMcp);
        }
        copyRecursive(srcMcp, dstMcp);
        copied.add("mcp:system");
    }

    private void copySystemDir(Path src, Path dst, List<String> copied, String label) throws IOException {
        if (!Files.isDirectory(src)) {
            return;
        }
        if (Files.exists(dst)) {
            deleteRecursive(dst);
        }
        Files.createDirectories(dst.getParent());
        copyRecursive(src, dst);
        copied.add(label);
    }

    private void writeSyncedMarker(Path targetAgentDir, String matchedBy, String relativePath) throws IOException {
        Path agentDir = targetAgentDir.resolve(".agent");
        Files.createDirectories(agentDir);
        Path marker = agentDir.resolve(".synced-from");
        String commit = readGitHead(targetAgentDir);
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("source", "git_dspace");
        content.put("matchedBy", matchedBy);
        content.put("relativePath", relativePath);
        content.put("commit", commit);
        content.put("syncedAt", Instant.now().toString());
        Files.writeString(marker, toJson(content), StandardCharsets.UTF_8);
    }

    private String readGitHead(Path dir) {
        try {
            return GitCommandRunner.gitHead(dir);
        } catch (Exception e) {
            return null;
        }
    }

    private static String toJson(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (var e : map.entrySet()) {
            if (!first) sb.append(",");
            first = false;
            sb.append("\"").append(e.getKey()).append("\":");
            Object v = e.getValue();
            if (v == null) {
                sb.append("null");
            } else if (v instanceof Number) {
                sb.append(v);
            } else {
                sb.append("\"").append(v.toString().replace("\"", "\\\"")).append("\"");
            }
        }
        sb.append("}");
        return sb.toString();
    }

    private static void copyRecursive(Path source, Path target) throws IOException {
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                String name = dir.getFileName().toString();
                if (name.equals(".git")) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                Path dst = target.resolve(source.relativize(dir));
                Files.createDirectories(dst);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path dst = target.resolve(source.relativize(file));
                Files.createDirectories(dst.getParent());
                Files.copy(file, dst, StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void deleteRecursive(Path path) throws IOException {
        if (!Files.exists(path)) return;
        Files.walkFileTree(path, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    // ── git clone/pull 内部实现 ──

    private AvatarAuthConfig buildAuth() {
        AvatarAuthConfig auth = new AvatarAuthConfig();
        auth.setUsername(props.getUsername());
        auth.setPassword(props.getPassword());
        return auth;
    }

    private void syncRepo(String name, String remoteUrl, Path local, AvatarAuthConfig auth) {
        try {
            String authUrl = GitCommandRunner.buildAuthenticatedUrl(remoteUrl, auth);
            if (isGitRepo(local)) {
                GitCommandRunner.runGit(List.of("remote", "set-url", "origin", authUrl), local);
                String before = GitCommandRunner.gitHead(local);
                GitCommandRunner.runGit(List.of("pull", "--ff-only"), local);
                String after = GitCommandRunner.gitHead(local);
                if (before != null && after != null && !before.equals(after)) {
                    log.info("Git dspace repo {} updated: {} -> {}", name, before, after);
                } else {
                    log.debug("Git dspace repo {} up to date", name);
                }
                return;
            }
            if (GitCommandRunner.pathExists(local) && !isEmptyDir(local)) {
                log.warn("Git dspace repo {} path exists but is not a git repo: {}", name, local);
                return;
            }
            if (local.getParent() != null) {
                Files.createDirectories(local.getParent());
            }
            log.info("Cloning git dspace repo {} -> {}", name, local);
            GitCommandRunner.runGit(List.of(
                    "clone", "--depth", "1", "--branch", props.getBranch(), authUrl, local.toString()), null);
        } catch (Exception e) {
            log.warn("Git dspace repo {} sync failed ({}): {}", name, local, e.getMessage());
        }
    }

    private static boolean isGitRepo(Path local) {
        return Files.isDirectory(local.resolve(".git"));
    }

    private static boolean isEmptyDir(Path local) throws Exception {
        if (!Files.exists(local)) {
            return true;
        }
        try (var stream = Files.list(local)) {
            return stream.findAny().isEmpty();
        }
    }
}
