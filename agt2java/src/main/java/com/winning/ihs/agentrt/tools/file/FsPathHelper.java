package com.winning.ihs.agentrt.tools.file;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.gurad.DgSpacePathGuard;
import com.winning.ihs.agentrt.asset.space.DgSpacePaths;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentRegistry;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** fs 工具路径解析 — 数字空间 materialsRoot + system/skills 等只读根。 */
public final class FsPathHelper {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(FsPathHelper.class);

    private FsPathHelper() {}

    public static Path resolveReadRoot(String userPath) {
        String normalized = normalizeFsUserPath(userPath);
        Path toolOutputCandidate = resolveToolOutputReadPath(normalized);
        if (toolOutputCandidate != null) {
            log.debug("resolveReadRoot branch=toolOutput, path={}", normalized);
            return toolOutputCandidate;
        }
        // 工作空间优先：省略 path 或相对路径，默认落到会话工作空间
        // （与 env cwd、write 相对路径对齐 — 双空间语义下默认读写工作空间）
        Path sessionCwd = resolveSessionReadDirectory();
        if (sessionCwd != null) {
            if (normalized == null || normalized.isBlank()) {
                return sessionCwd;
            }
            if (!Path.of(normalized).isAbsolute()) {
                return sessionCwd.resolve(normalized).toAbsolutePath().normalize();
            }
            // 绝对路径落在工作空间下 → 直接通过（不依赖 fullAccess 的 dgspace repoRoot）
            Path absCandidate = Path.of(normalized).toAbsolutePath().normalize();
            if (absCandidate.startsWith(sessionCwd)) {
                return absCandidate;
            }
            log.warn("resolveReadRoot absOutsideSessionCwd: sessionCwd={}, abs={}", sessionCwd, absCandidate);
        } else {
            log.warn("resolveReadRoot sessionCwd=null, falling through, path={}", normalized);
        }
        if (currentCallerFullAccess()) {
            Path repoRoot = currentDgSpaceRepoRoot();
            if (repoRoot != null) {
                log.warn("resolveReadRoot branch=fullAccess, path={}, repoRoot={}", normalized, repoRoot);
                return DgSpacePathGuard.resolveReadPathFullAccess(normalized, repoRoot);
            }
        }
        List<Path> roots = allowedReadRoots();
        if (!roots.isEmpty()) {
            log.warn("resolveReadRoot branch=anyRoot, path={}, roots={}", normalized, roots);
            return DgSpacePathGuard.resolveReadPathAnyRoot(normalized, roots);
        }
        if (normalized == null || normalized.isBlank()) {
            return Path.of(Instance.directory());
        }
        return Path.of(normalized);
    }

    /** list/glob/grep 省略 path 时默认列前端工作空间（与 env cwd、write 相对路径一致）。 */
    private static Path resolveCapturedSessionReadDirectory() {
        String captured = RequestCtx.capturedSessionDirectory();
        if (captured == null || captured.isBlank()) {
            return null;
        }
        Path cwd = Path.of(captured.trim()).toAbsolutePath().normalize();
        return Files.isDirectory(cwd) ? cwd : null;
    }

    /** 读/写/list 相对路径与 env cwd 对齐：优先前端会话目录。 */
    private static Path resolveSessionReadDirectory() {
        String dir = RequestCtx.sessionDirectory();
        if (dir == null || dir.isBlank()) {
            return resolveCapturedSessionReadDirectory();
        }
        Path cwd = Path.of(dir.trim()).toAbsolutePath().normalize();
        return Files.isDirectory(cwd) ? cwd : null;
    }

    /** 去掉 @ 前缀与首尾空白（LLM / 用户 @引用 常带 @）。 */
    static String normalizeFsUserPath(String userPath) {
        if (userPath == null) {
            return null;
        }
        String t = userPath.trim();
        if (t.startsWith("@")) {
            t = t.substring(1).trim();
        }
        return t;
    }

    /** 解析只读路径；若精确文件名不存在，尝试同目录模糊匹配（引号/标点变体、序号前缀）。 */
    public static Path resolveExistingReadFile(String userPath) throws IOException {
        long t0 = System.currentTimeMillis();
        String normalized = normalizeFsUserPath(userPath);
        if (normalized != null && !normalized.isBlank() && !Path.of(normalized).isAbsolute()) {
            Path sessionCwd = resolveSessionReadDirectory();
            if (sessionCwd != null) {
                Path inWorkspace = sessionCwd.resolve(normalized).toAbsolutePath().normalize();
                long tf0 = System.currentTimeMillis();
                Path fuzzy = FuzzyResolver.resolveExistingFile(inWorkspace);
                long tf1 = System.currentTimeMillis();
                if (tf1 - tf0 > 100) {
                    log.warn("resolveExistingReadFile fuzzy(relative) slow: {}ms, path={}", tf1 - tf0, inWorkspace);
                }
                if (Files.exists(fuzzy)) {
                    long total = System.currentTimeMillis() - t0;
                    if (total > 100) log.warn("resolveExistingReadFile slow: {}ms, path={}", total, userPath);
                    return fuzzy;
                }
            }
        }
        long tr0 = System.currentTimeMillis();
        Path resolved = resolveReadRoot(normalized);
        long tr1 = System.currentTimeMillis();
        long tf0 = System.currentTimeMillis();
        Path result = FuzzyResolver.resolveExistingFile(resolved);
        long tf1 = System.currentTimeMillis();
        if (tr1 - tr0 > 100) {
            log.warn("resolveReadRoot slow: {}ms, path={}, resolved={}", tr1 - tr0, normalized, resolved);
        }
        if (tf1 - tf0 > 100) {
            log.warn("resolveExistingReadFile fuzzy(absolute) slow: {}ms, resolved={}, isRegularFile={}",
                    tf1 - tf0, resolved, Files.isRegularFile(resolved));
        }
        long total = System.currentTimeMillis() - t0;
        if (total > 100) {
            log.warn("resolveExistingReadFile slow: {}ms, path={}, resolved={}, result={}",
                    total, userPath, resolved, result);
        }
        return result;
    }

    public static Path resolveWritePath(String userPath) {
        // 写入 cwd 与 env 提示的 cwd 保持一致：前端会话目录（用户工作空间）优先，
        // 其次 Instance.directory()（绑定数字空间后为 materialsRoot）。
        Path cwd = Path.of(RequestCtx.sessionDirectory()).toAbsolutePath().normalize();
        Path materialsRootRaw = RequestCtx.currentMaterialsRoot();
        final Path materialsRoot = materialsRootRaw == null
                ? null : materialsRootRaw.toAbsolutePath().normalize();
        // 可写根（cwd / materialsRoot）不应被只读根拦截：剔除覆盖它们的只读根，
        // 否则 build 智能体绑定 materialsRoot=工作空间后，工作空间会同时进入只读根而拒绝写入。
        List<Path> readOnly = allowedReadRoots().stream()
                .filter(p -> !coversWritableRoot(p, cwd, materialsRoot))
                .toList();
        if (currentCallerFullAccess()) {
            Path repoRoot = currentDgSpaceRepoRoot();
            if (repoRoot != null) {
                // 可写根：工作空间 cwd 优先 + dgspace repoRoot；禁入段跳过（fullAccess）
                List<Path> writable = new java.util.ArrayList<>();
                writable.add(cwd);
                writable.add(repoRoot);
                return DgSpacePathGuard.resolveWritePathWithWorkspace(
                        userPath, cwd, writable, readOnly, true);
            }
        }
        // 可写根：工作空间 cwd 优先 + materialsRoot（若绑定）；禁入段校验
        List<Path> writable = new java.util.ArrayList<>();
        writable.add(cwd);
        if (materialsRoot != null) {
            writable.add(materialsRoot);
        }
        return DgSpacePathGuard.resolveWritePathWithWorkspace(
                userPath, cwd, writable, readOnly, false);
    }

    /** 只读根若等于或包含可写根（cwd / materialsRoot），写入时不应据此拦截。 */
    static boolean coversWritableRoot(Path readOnlyRoot, Path cwd, Path materialsRoot) {
        if (readOnlyRoot == null) {
            return false;
        }
        Path ro = readOnlyRoot.toAbsolutePath().normalize();
        if (cwd != null && (cwd.equals(ro) || cwd.startsWith(ro))) {
            return true;
        }
        if (materialsRoot != null && (materialsRoot.equals(ro) || materialsRoot.startsWith(ro))) {
            return true;
        }
        return false;
    }

    /** 写/改文件前校验：数字空间三仓、materials、system 资源、skill 目录均不可写。 */
    public static void assertWritable(String userPath) {
        resolveWritePath(userPath);
    }

    /** 当前调用方智能体是否标记为 fullAccess（绕过 DgSpacePathGuard 禁入段）。 */
    static boolean currentCallerFullAccess() {
        String agentName = ContextHolder.getAgentName();
        if (agentName == null || agentName.isBlank()) {
            return false;
        }
        try {
            AgentInfo info = AgentRegistry.get(agentName.trim());
            return info != null && info.isFullAccess();
        } catch (Exception ignored) {
            return false;
        }
    }

    /** 当前数字空间 repo 根（未配置时返回 null）。 */
    static Path currentDgSpaceRepoRoot() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props == null) {
            return null;
        }
        String repoRootStr = props.getDgSpace().getRepoRoot();
        if (repoRootStr == null || repoRootStr.isBlank()) {
            return null;
        }
        try {
            Path repo = DgSpacePaths.repoRoot(props);
            return java.nio.file.Files.isDirectory(repo) ? repo : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    public static String readPathError(DgSpacePathGuard.ForbiddenPathException e) {
        String msg = e != null ? e.getMessage() : null;
        if (msg == null || msg.isBlank()) {
            return pathNotAccessibleMessage();
        }
        if (msg.startsWith("Forbidden segment:")
                || msg.startsWith("Path outside digital space")
                || msg.startsWith("Write to read-only path")
                || msg.startsWith("Path not allowed")) {
            return pathNotAccessibleMessage();
        }
        return msg;
    }

    private static String pathNotAccessibleMessage() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        return props != null && props.isZh() ? "路径不可访问" : "Path not accessible";
    }

    /**
     * 只读根顺序：agent/avatar materials → system/skills|tools|...
     * 技能附属文件通过 skill 工具内联，不通过 fs 工具暴露 .agent 等内部路径。
     */
    static List<Path> allowedReadRoots() {
        Set<Path> ordered = new LinkedHashSet<>();
        // 工作空间（会话 directory）作为可读根 — 让绝对路径也能访问工作空间
        Path sessionCwd = resolveSessionReadDirectory();
        if (sessionCwd != null) {
            ordered.add(sessionCwd.toAbsolutePath().normalize());
        }
        Path materialsRoot = RequestCtx.currentMaterialsRoot();
        if (materialsRoot != null) {
            ordered.add(materialsRoot.toAbsolutePath().normalize());
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props != null && props.getDgSpace().getRepoRoot() != null
                && !props.getDgSpace().getRepoRoot().isBlank()) {
            ordered.addAll(DgSpacePaths.systemFsAssetRoots(props));
        }
        if (shouldAttachBrowseRoots(props)) {
            for (Path root : DgSpacePaths.fsBrowseReadRoots(props, RequestCtx.currentUserId())) {
                ordered.add(root);
            }
        }
        return List.copyOf(ordered);
    }

    /** 超大工具结果落盘目录 — 只读放行，不参与 write 的 extra 只读根。 */
    private static Path resolveToolOutputReadPath(String userPath) {
        if (userPath == null || userPath.isBlank()) {
            return null;
        }
        Path candidate = Path.of(userPath).isAbsolute()
                ? Path.of(userPath).toAbsolutePath().normalize()
                : null;
        if (candidate == null) {
            return null;
        }
        Path toolOutput = RunDirResolver.resolveToolOutputDir(AgentRTProp.INSTANCE)
                .toAbsolutePath().normalize();
        return candidate.startsWith(toolOutput) ? candidate : null;
    }

    /** 已绑定数字空间智能体/分身，或会话 cwd 落在 repo_root 下时，附加三仓浏览根。 */
    private static boolean shouldAttachBrowseRoots(AgentRTProp props) {
        if (props == null) {
            return false;
        }
        String repoRootStr = props.getDgSpace().getRepoRoot();
        if (repoRootStr == null || repoRootStr.isBlank()) {
            return false;
        }
        Path repo = DgSpacePaths.repoRoot(props);
        if (!Files.isDirectory(repo)) {
            return false;
        }
        if (RequestCtx.currentDgSpaceRef() != null) {
            return true;
        }
        Path cwd = Path.of(Instance.directory()).toAbsolutePath().normalize();
        return cwd.startsWith(repo);
    }
}
