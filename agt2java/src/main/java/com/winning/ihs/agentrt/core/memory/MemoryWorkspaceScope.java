package com.winning.ihs.agentrt.core.memory;

/**
 * workspace_scope 解析
 * 优先级：avatar > agent dirId > frontend directory > fallback agentName
 */
public class MemoryWorkspaceScope {

    public static final String GLOBAL = "";

    public static String resolve(String agentName, String sessionDirectory) {
        if (sessionDirectory == null || sessionDirectory.isBlank()) {
            return fallback(agentName);
        }

        // 优先级 1：avatar
        if (sessionDirectory.contains("/avatar-") || sessionDirectory.contains("/avatars/")) {
            String avatarDir = extractLastSegment(sessionDirectory);
            return "avatar:" + avatarDir;
        }

        // 优先级 2：agent 目录
        int agentsIdx = sessionDirectory.indexOf("/agents/");
        if (agentsIdx >= 0) {
            String rest = sessionDirectory.substring(agentsIdx + "/agents/".length());
            String agentDirId = rest.split("/")[0];
            if (!agentDirId.isBlank()) {
                return "agent:" + agentDirId;
            }
        }

        // 优先级 3：前端 directory
        String dirName = extractLastSegment(sessionDirectory);
        if (!dirName.isBlank() && !dirName.equals("/")) {
            return "wspace:" + dirName;
        }

        // 优先级 4：兜底
        return fallback(agentName);
    }

    public static String forUserLevel() {
        return GLOBAL;
    }

    public static String forType(MemoryType type, String agentName, String sessionDirectory) {
        if (type.isUserLevel()) {
            return GLOBAL;
        }
        return resolve(agentName, sessionDirectory);
    }

    private static String fallback(String agentName) {
        if (agentName != null && !agentName.isBlank()) {
            return "agent:" + agentName;
        }
        return GLOBAL;
    }

    private static String extractLastSegment(String path) {
        if (path == null) return "";
        String normalized = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        int lastSlash = normalized.lastIndexOf('/');
        return lastSlash >= 0 ? normalized.substring(lastSlash + 1) : normalized;
    }
}
