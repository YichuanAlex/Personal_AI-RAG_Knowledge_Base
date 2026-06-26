package com.winning.ihs.agentrt.tools.file;

import com.winning.ihs.agentrt.core.gurad.DgSpacePathGuard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** write / write_begin / write_content 共用的落盘辅助。 */
public final class WriteFileSupport {

    private WriteFileSupport() {}

    public static Map<String, Object> writeStringToPath(String path, String content) {
        if (path == null || path.isBlank()) {
            return Map.of("error", "Path is required");
        }
        if (content == null) {
            return Map.of("error", "Content is required", "path", path);
        }
        try {
            Path target = DgSpaceFsPathHelper.resolveWritePath(path);
            Path parent = target.getParent();
            if (parent != null && !Files.isDirectory(parent)) {
                Files.createDirectories(parent);
            }
            Files.writeString(target, content);
            return Map.of("path", target.toString(), "chars_written", content.length());
        } catch (DgSpacePathGuard.ForbiddenPathException e) {
            return Map.of("error", DgSpaceFsPathHelper.readPathError(e), "path", path);
        } catch (IOException e) {
            return Map.of("error", "Failed to write file: " + e.getMessage(), "path", path);
        }
    }

    public static Map<String, Object> prepareEmptyFile(String path) {
        return writeStringToPath(path, "");
    }

    public static Path resolveTarget(String path) {
        return DgSpaceFsPathHelper.resolveWritePath(path);
    }
}
