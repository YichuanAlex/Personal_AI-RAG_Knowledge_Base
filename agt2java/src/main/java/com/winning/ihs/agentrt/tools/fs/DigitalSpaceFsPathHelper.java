package com.winning.ihs.agentrt.tools.fs;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathGuard;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathResolver;
import com.winning.ihs.agentrt.core.project.Instance;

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
                .filter(p -> materialsRoot == null || !p.equals(materialsRoot.toAbsolutePath().normalize()))
                .toList();
        try {
            return DigitalSpacePathGuard.resolveWritePath(userPath, cwd, materialsRoot, extra);
        } catch (DigitalSpacePathGuard.ForbiddenPathException e) {
            throw e;
        }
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
        return List.copyOf(ordered);
    }
}
