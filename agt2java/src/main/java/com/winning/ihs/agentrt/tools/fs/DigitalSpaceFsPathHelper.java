package com.winning.ihs.agentrt.tools.fs;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathGuard;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathResolver;
import com.winning.ihs.agentrt.core.project.Instance;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** fs 工具路径解析 — 数字空间 materialsRoot + system/skills 等只读根。 */
public final class DigitalSpaceFsPathHelper {

    private DigitalSpaceFsPathHelper() {}

    public static Path resolveReadRoot(String userPath) {
        List<Path> roots = allowedReadRoots();
        if (!roots.isEmpty()) {
            return DigitalSpacePathGuard.resolveReadPathAnyRoot(userPath, roots);
        }
        if (userPath == null || userPath.isBlank()) {
            return Path.of(Instance.directory());
        }
        return Path.of(userPath);
    }

    public static Path resolveWritePath(String userPath) {
        Path cwd = Path.of(Instance.directory());
        List<Path> readOnly = allowedReadRoots();
        Path materialsRoot = RequestCtx.currentMaterialsRoot();
        List<Path> extra = readOnly.stream()
                .filter(p -> !coversMaterialsRoot(p, materialsRoot))
                .toList();
        return DigitalSpacePathGuard.resolveWritePath(userPath, cwd, materialsRoot, extra);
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

    public static String readPathError(DigitalSpacePathGuard.ForbiddenPathException e) {
        return e.getMessage();
    }

    /**
     * 只读根顺序：当前 skill 目录 → agent/avatar materials → system/skills|tools|...
     * 分身场景不包含 users/.../resource/（隔离）。
     */
    static List<Path> allowedReadRoots() {
        Set<Path> ordered = new LinkedHashSet<>();
        Path skillRoot = RequestCtx.currentSkillReadRoot();
        if (skillRoot != null) {
            ordered.add(skillRoot.toAbsolutePath().normalize());
        }
        Path materialsRoot = RequestCtx.currentMaterialsRoot();
        if (materialsRoot != null) {
            ordered.add(materialsRoot.toAbsolutePath().normalize());
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props != null && props.getDigitalSpace().getRepoRoot() != null
                && !props.getDigitalSpace().getRepoRoot().isBlank()) {
            ordered.addAll(DigitalSpacePathResolver.systemResourceRoots(props));
        }
        if (shouldAttachBrowseRoots(props)) {
            for (Path root : DigitalSpacePathResolver.fsBrowseReadRoots(props, RequestCtx.currentUserId())) {
                ordered.add(root);
            }
        }
        return List.copyOf(ordered);
    }

    /** 已绑定数字空间智能体/分身，或会话 cwd 落在 repo_root 下时，附加三仓浏览根。 */
    private static boolean shouldAttachBrowseRoots(AgentRTProp props) {
        if (props == null) {
            return false;
        }
        String repoRootStr = props.getDigitalSpace().getRepoRoot();
        if (repoRootStr == null || repoRootStr.isBlank()) {
            return false;
        }
        Path repo = DigitalSpacePathResolver.repoRoot(props);
        if (!Files.isDirectory(repo)) {
            return false;
        }
        if (RequestCtx.currentDigitalSpaceRef() != null) {
            return true;
        }
        Path cwd = Path.of(Instance.directory()).toAbsolutePath().normalize();
        return cwd.startsWith(repo);
    }
}
