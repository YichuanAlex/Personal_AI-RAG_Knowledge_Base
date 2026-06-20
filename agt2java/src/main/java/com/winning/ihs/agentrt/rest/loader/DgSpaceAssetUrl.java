package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.asset.dgspace.DgSpacePaths;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;

/** 将分身/智能体目录内的相对头像路径解析为可访问的 HTTP URL。 */
public final class DgSpaceAssetUrl {

    public static final String API_PREFIX = "/agentrt/dgspace/asset";

    private DgSpaceAssetUrl() {}

    public static String resolve(Path workspaceRoot, String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) return null;
        String trimmed = rawUrl.trim();
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("data:")) {
            return trimmed;
        }
        if (trimmed.startsWith(API_PREFIX)) {
            return trimmed;
        }
        if (workspaceRoot == null) return null;

        String relative = trimmed;
        if (relative.startsWith("./")) relative = relative.substring(2);
        while (relative.startsWith("/")) relative = relative.substring(1);

        Path file = workspaceRoot.resolve(relative).toAbsolutePath().normalize();
        Path repoRoot = DgSpacePaths.repoRoot(AgentRTProp.INSTANCE).toAbsolutePath().normalize();
        if (!file.startsWith(repoRoot)) {
            return null;
        }
        Path repoRelative = repoRoot.relativize(file);
        if (repoRelative.startsWith("..")) {
            return null;
        }
        String pathParam = repoRelative.toString().replace('\\', '/');
        return API_PREFIX + "?path=" + URLEncoder.encode(pathParam, StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    public static void applyAppearanceToAvatarMeta(Map<String, Object> avatarMeta, Path workspaceRoot, Map<?, ?> appearance) {
        if (appearance == null || avatarMeta == null) return;
        avatarMeta.put("appearance", appearance);
        Object avatarUrl = appearance.get("avatar_url");
        if (avatarUrl == null) avatarUrl = appearance.get("avatarUrl");
        if (avatarUrl instanceof String raw && !raw.isBlank()) {
            String resolved = resolve(workspaceRoot, raw);
            if (resolved != null) {
                avatarMeta.put("avatarUrl", resolved);
            }
        }
    }
}
