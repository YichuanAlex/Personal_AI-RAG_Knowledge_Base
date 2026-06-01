package com.winning.ihs.agentrt.tools.fs;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathGuard;
import com.winning.ihs.agentrt.core.project.Instance;

import java.nio.file.Path;

/** fs 工具路径解析 — 数字空间 materialsRoot 优先，否则回退 cwd。 */
public final class DigitalSpaceFsPathHelper {

    private DigitalSpaceFsPathHelper() {}

    public static Path resolveReadRoot(String userPath) {
        Path materialsRoot = RequestCtx.currentMaterialsRoot();
        if (materialsRoot != null) {
            try {
                return DigitalSpacePathGuard.resolveReadPath(userPath, materialsRoot);
            } catch (DigitalSpacePathGuard.ForbiddenPathException e) {
                throw e;
            }
        }
        if (userPath == null || userPath.isBlank()) {
            return Path.of(Instance.directory());
        }
        return Path.of(userPath);
    }

    public static Path resolveWritePath(String userPath) {
        Path cwd = Path.of(Instance.directory());
        try {
            return DigitalSpacePathGuard.resolveWritePath(userPath, cwd, RequestCtx.currentMaterialsRoot());
        } catch (DigitalSpacePathGuard.ForbiddenPathException e) {
            throw e;
        }
    }

    public static String readPathError(DigitalSpacePathGuard.ForbiddenPathException e) {
        return e.getMessage();
    }
}
