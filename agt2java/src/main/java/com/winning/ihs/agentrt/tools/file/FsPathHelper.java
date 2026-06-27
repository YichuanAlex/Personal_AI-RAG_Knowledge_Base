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

    private FsPathHelper() {}

    public static Path resolveReadRoot(String userPath) {
        Path toolOutputCandidate = resolveToolOutputReadPath(userPath);
        if (toolOutputCandidate != null) {
            return toolOutputCandidate;
        }
        if (currentCallerFullAccess()) {
            Path repoRoot = currentDgSpaceRepoRoot();
            if (repoRoot != null) {
                return DgSpacePathGuard.resolveReadPathFullAccess(userPath, repoRoot);
            }
        }
        List<Path> roots = allowedReadRoots();
        if (!roots.isEmpty()) {
            return DgSpacePathGuard.resolveReadPathAnyRoot(userPath, roots);
        }
        if (userPath == null || userPath.isBlank()) {
            return Path.of(Instance.directory());
        }
        return Path.of(userPath);
    }

    /** 解析只读路径；若精确文件名不存在，尝试同目录模糊匹配（引号/标点变体、序号前缀）。 */
    public static Path resolveExistingReadFile(String userPath) throws IOException {
        Path resolved = resolveReadRoot(userPath);
        return FuzzyResolver.resolveExistingFile(resolved);
    }

    public static Path resolveWritePath(String userPath) {
        if (currentCallerFullAccess()) {
            Path repoRoot = currentDgSpaceRepoRoot();
            if (repoRoot != null) {
                List<Path> readOnly = allowedReadRoots();
                return DgSpacePathGuard.resolveWritePathFullAccess(userPath, repoRoot, readOnly);
            }
        }
        Path cwd = Path.of(Instance.directory());
        List<Path> readOnly = allowedReadRoots();
        Path materialsRoot = RequestCtx.currentMaterialsRoot();
        List<Path> extra = readOnly.stream()
                .filter(p -> !coversMaterialsRoot(p, materialsRoot))
                .toList();
        return DgSpacePathGuard.resolveWritePath(userPath, cwd, materialsRoot, extra);
    }

    /** 可写 materialsRoot 本身及其祖先路径不应作为 extra 只读根拦截写入。 */
    static boolean coversMaterialsRoot(Path readOnlyRoot, Path materialsRoot) {
        if (materialsRoot == null || readOnlyRoot == null) {
            return false;
        }
        Path ro = readOnlyRoot.toAbsolutePath().normalize();
        Path mat = materialsRoot.toAbsolutePath().normalize();
        return mat.equals(ro) || mat.startsWith(ro);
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
