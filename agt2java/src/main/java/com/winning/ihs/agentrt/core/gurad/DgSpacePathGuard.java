package com.winning.ihs.agentrt.core.gurad;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** 数字空间资料路径校验 — 只读区边界与禁入段。 */
public final class DgSpacePathGuard implements AgentGuard {

    public static final class ForbiddenPathException extends RuntimeException {
        public ForbiddenPathException(String message) {
            super(message);
        }
    }

    private static final Set<String> FORBIDDEN_SEGMENTS = Set.of(".agent", ".git", ".gitkeep");

    public static final DgSpacePathGuard INSTANCE = new DgSpacePathGuard();

    private DgSpacePathGuard() {}

    @Override
    public String guardId() {
        return "dgspace-path";
    }

    public static Path resolveReadPath(String userPath, Path materialsRoot) {
        return resolveReadPathAnyRoot(userPath, List.of(materialsRoot));
    }

    /** 在多个只读根下解析路径（如 materialsRoot + system/skills）；任一匹配即通过 */
    public static Path resolveReadPathAnyRoot(String userPath, List<Path> roots) {
        if (roots == null || roots.isEmpty()) {
            throw new ForbiddenPathException("materialsRoot not set");
        }
        ForbiddenPathException lastOutside = null;
        ForbiddenPathException lastForbidden = null;
        for (Path root : roots) {
            if (root == null) {
                continue;
            }
            try {
                return resolveReadPathUnderRoot(userPath, root);
            } catch (ForbiddenPathException e) {
                if (e.getMessage() != null && e.getMessage().startsWith("Path outside digital space")) {
                    lastOutside = e;
                } else {
                    lastForbidden = e;
                }
            }
        }
        if (lastForbidden != null) {
            throw lastForbidden;
        }
        if (lastOutside != null) {
            throw lastOutside;
        }
        throw new ForbiddenPathException("Path not allowed");
    }

    private static Path resolveReadPathUnderRoot(String userPath, Path materialsRoot) {
        if (materialsRoot == null) {
            throw new ForbiddenPathException("materialsRoot not set");
        }
        Path root = materialsRoot.toAbsolutePath().normalize();
        Path candidate;
        if (userPath == null || userPath.isBlank()) {
            candidate = root;
        } else if (Path.of(userPath).isAbsolute()) {
            candidate = Path.of(userPath).toAbsolutePath().normalize();
        } else {
            candidate = root.resolve(userPath).toAbsolutePath().normalize();
        }
        assertUnderRoot(candidate, root);
        assertNoForbiddenSegment(root.relativize(candidate));
        return candidate;
    }

    public static void assertUnderRoot(Path candidate, Path root) {
        if (!candidate.startsWith(root)) {
            throw new ForbiddenPathException("Path outside digital space: " + candidate);
        }
    }

    static void assertNoForbiddenSegment(Path relative) {
        for (Path part : relative) {
            if (FORBIDDEN_SEGMENTS.contains(part.toString())) {
                throw new ForbiddenPathException("Forbidden segment: " + part);
            }
        }
    }

    /**
     * fullAccess 读路径解析 — 根放宽到 dgspace repo root，跳过禁入段（允许 .agent）。
     * 用于内置全访问智能体（build/plan/ask）探索/管理整个数字空间。
     */
    public static Path resolveReadPathFullAccess(String userPath, Path repoRoot) {
        if (repoRoot == null) {
            throw new ForbiddenPathException("dgspace repoRoot not set");
        }
        Path root = repoRoot.toAbsolutePath().normalize();
        Path candidate;
        if (userPath == null || userPath.isBlank()) {
            candidate = root;
        } else if (Path.of(userPath).isAbsolute()) {
            candidate = Path.of(userPath).toAbsolutePath().normalize();
        } else {
            candidate = root.resolve(userPath).toAbsolutePath().normalize();
        }
        assertUnderRoot(candidate, root);
        return candidate;
    }

    /**
     * fullAccess 写路径解析 — 根放宽到 repo root，跳过禁入段，但仍禁止写只读根（system/skills 等）。
     */
    public static Path resolveWritePathFullAccess(String userPath, Path repoRoot, List<Path> readOnlyRoots) {
        Path resolved = resolveReadPathFullAccess(userPath, repoRoot);
        assertWritableNotUnderReadOnlyRoots(resolved, readOnlyRoots);
        return resolved;
    }

    /**
     * 写路径解析（工作空间优先）：
     * <ul>
     *   <li>relative/empty → 解析到 workspace（前端工作空间优先）</li>
     *   <li>absolute → 必须落在 writableRoots 之一下</li>
     *   <li>仍禁止写入 readOnlyRoots（system/skills 等）；可写根不应在只读根中</li>
     *   <li>禁入段 .agent/.git — allowForbiddenSegments=false 时校验（fullAccess 跳过）</li>
     * </ul>
     *
     * @param workspace             工作空间 cwd（relative 落点，优先级最高）
     * @param writableRoots         可写根（含 workspace 与 materialsRoot/repoRoot 等）
     * @param readOnlyRoots         只读根（system/skills 等）
     * @param allowForbiddenSegments true 时跳过 .agent/.git 禁入段（内置 fullAccess 智能体）
     */
    public static Path resolveWritePathWithWorkspace(String userPath, Path workspace,
                                                     List<Path> writableRoots,
                                                     List<Path> readOnlyRoots,
                                                     boolean allowForbiddenSegments) {
        Path cwd = workspace.toAbsolutePath().normalize();
        Path candidate;
        if (userPath == null || userPath.isBlank()) {
            candidate = cwd;
        } else if (Path.of(userPath).isAbsolute()) {
            candidate = Path.of(userPath).toAbsolutePath().normalize();
        } else {
            candidate = cwd.resolve(userPath).toAbsolutePath().normalize();
        }
        Path owningRoot = null;
        for (Path r : writableRoots) {
            if (r == null) {
                continue;
            }
            Path root = r.toAbsolutePath().normalize();
            if (candidate.startsWith(root)) {
                owningRoot = root;
                break;
            }
        }
        if (owningRoot == null) {
            throw new ForbiddenPathException("Path outside digital space: " + candidate);
        }
        if (!allowForbiddenSegments) {
            assertNoForbiddenSegment(owningRoot.relativize(candidate));
        }
        assertWritableNotUnderReadOnlyRoots(candidate, readOnlyRoots);
        return candidate;
    }

    /** list/glob/grep：在 listDir 下列举时是否展示该条目（隐藏 .agent/.git 等禁入段）。 */
    public static boolean isVisibleListingEntry(Path listDir, Path entry, Path materialsRoot) {
        return isVisibleListingEntry(listDir, entry, materialsRoot, false);
    }

    /** 重载：showForbidden=true 时显示所有条目（含 .agent），供 fullAccess 调用方使用。 */
    public static boolean isVisibleListingEntry(Path listDir, Path entry, Path materialsRoot, boolean showForbidden) {
        if (showForbidden) {
            return true;
        }
        if (listDir == null || entry == null) {
            return true;
        }
        Path listRoot = listDir.toAbsolutePath().normalize();
        Path normalized = entry.toAbsolutePath().normalize();
        if (materialsRoot != null) {
            Path mat = materialsRoot.toAbsolutePath().normalize();
            if (normalized.startsWith(mat)) {
                return isVisibleUnderMaterialsRoot(materialsRoot, entry);
            }
        }
        if (!normalized.startsWith(listRoot)) {
            return true;
        }
        if (normalized.equals(listRoot)) {
            return true;
        }
        try {
            assertNoForbiddenSegment(listRoot.relativize(normalized));
            return true;
        } catch (ForbiddenPathException e) {
            return false;
        }
    }

    /** list/glob/grep 在 materials_root 下是否可见（跳过 .agent/.git 等禁入段） */
    public static boolean isVisibleUnderMaterialsRoot(Path materialsRoot, Path candidate) {
        if (materialsRoot == null || candidate == null) {
            return true;
        }
        Path root = materialsRoot.toAbsolutePath().normalize();
        Path normalized = candidate.toAbsolutePath().normalize();
        if (!normalized.startsWith(root)) {
            return true;
        }
        if (normalized.equals(root)) {
            return true;
        }
        try {
            assertNoForbiddenSegment(root.relativize(normalized));
            return true;
        } catch (ForbiddenPathException e) {
            return false;
        }
    }

    /**
     * write/edit 路径解析。
     * <ul>
     *   <li>已绑定 materialsRoot：仅允许写入该资料根下（禁止 ../ 逃逸、.agent 等禁入段、system/skills 等只读根）</li>
     *   <li>未绑定：相对路径解析到会话 cwd</li>
     * </ul>
     */
    public static Path resolveWritePath(String userPath, Path cwd, Path materialsRoot) {
        return resolveWritePath(userPath, cwd, materialsRoot, List.of());
    }

    public static Path resolveWritePath(String userPath, Path cwd, Path materialsRoot, List<Path> extraReadOnlyRoots) {
        if (materialsRoot != null) {
            Path resolved = resolveReadPathUnderRoot(userPath, materialsRoot);
            assertWritableNotUnderReadOnlyRoots(resolved, extraReadOnlyRoots);
            return resolved;
        }
        Path resolved = Path.of(userPath).isAbsolute()
                ? Path.of(userPath).toAbsolutePath().normalize()
                : Path.of(cwd.toString(), userPath).toAbsolutePath().normalize();
        assertWritableNotUnderReadOnlyRoots(resolved, extraReadOnlyRoots);
        return resolved;
    }

    private static void assertWritableNotUnderReadOnlyRoots(Path resolved, List<Path> readOnlyRoots) {
        if (readOnlyRoots == null) {
            return;
        }
        for (Path root : readOnlyRoots) {
            if (root == null) {
                continue;
            }
            Path normalizedRoot = root.toAbsolutePath().normalize();
            if (resolved.startsWith(normalizedRoot)) {
                throw new ForbiddenPathException("Write to read-only path is not allowed: " + resolved);
            }
        }
    }
}
