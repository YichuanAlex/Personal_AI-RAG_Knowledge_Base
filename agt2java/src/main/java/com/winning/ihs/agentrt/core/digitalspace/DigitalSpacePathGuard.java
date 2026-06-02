package com.winning.ihs.agentrt.core.digitalspace;

import java.nio.file.Path;
import java.util.Set;

/** 数字空间资料路径校验 — 只读区边界与禁入段。 */
public final class DigitalSpacePathGuard {

    public static final class ForbiddenPathException extends RuntimeException {
        public ForbiddenPathException(String message) {
            super(message);
        }
    }

    private static final Set<String> FORBIDDEN_SEGMENTS = Set.of(".agent", ".git", ".gitkeep");

    private DigitalSpacePathGuard() {}

    public static Path resolveReadPath(String userPath, Path materialsRoot) {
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

    /** write 工具：禁止写入 materialsRoot */
    public static Path resolveWritePath(String userPath, Path cwd, Path materialsRoot) {
        Path resolved = Path.of(userPath).isAbsolute()
                ? Path.of(userPath).toAbsolutePath().normalize()
                : Path.of(cwd.toString(), userPath).toAbsolutePath().normalize();
        if (materialsRoot != null) {
            Path root = materialsRoot.toAbsolutePath().normalize();
            if (resolved.startsWith(root)) {
                throw new ForbiddenPathException("Write to digital space materials is not allowed");
            }
        }
        return resolved;
    }
}
