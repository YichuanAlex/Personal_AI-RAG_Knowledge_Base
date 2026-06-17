package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

/**
 * workspace_scope 解析
 *
 * 步骤 0：从 session.directory 中剥离 dgspace.repoRoot 前缀，
 * 得到 dgspace 内部的相对路径（如 wspace、agents/mdtms）。
 * 这样不同机器的绝对路径差异被消除，同一项目得到一致的 scope。
 * repoRoot 来自可配置的 agentrt.dgspace.repo-root，不硬编码目录名。
 *
 * 优先级：avatar > agent dirId > dgspace 相对路径 > fallback agentName
 *
 * 示例（repoRoot = /Users/kami/workspace/ihs_agtjava/dgspace）：
 * - /Users/kami/workspace/ihs_agtjava/dgspace/wspace → wspace:wspace
 * - F:\2026\mdt\ihs_agtjava\dgspace\wspace → wspace:wspace（Windows 反斜杠自动转换）
 * - .../dgspace/agents/mdtms → agent:mdtms
 * - .../dgspace/agents/mdtms/avatar-xxx → avatar:xxx
 */
public class MemoryWorkspaceScope {

    public static final String GLOBAL = "";

    /** @deprecated 用于 AgentInfo.options 中标记 agent dirId 的 key */
    public static final String OPTION_DGSPACE_AGENT_ID = "dgspace_agent_id";

    public static String resolve(String agentName, String sessionDirectory) {
        if (sessionDirectory == null || sessionDirectory.isBlank()) {
            return fallback(agentName);
        }

        // 步骤 0：剥离 repoRoot 前缀 → 只保留 dgspace 内部的相对路径
        String relativePath = stripRepoRoot(sessionDirectory);

        // 优先级 1：avatar
        if (relativePath.contains("/avatar-") || relativePath.contains("/avatars/")) {
            String avatarDir = extractLastSegment(relativePath);
            return "avatar:" + avatarDir;
        }

        // 优先级 2：agent 目录
        int agentsIdx = relativePath.indexOf("/agents/");
        if (agentsIdx >= 0) {
            String rest = relativePath.substring(agentsIdx + "/agents/".length());
            String agentDirId = rest.split("/")[0];
            if (!agentDirId.isBlank()) {
                return "agent:" + agentDirId;
            }
        }

        // 优先级 3：前端 directory（取 dgspace 内部路径的最后一段）
        String dirName = extractLastSegment(relativePath);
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

    /**
     * 从 session.directory 中剥离 repoRoot 前缀，得到 dgspace 内部相对路径。
     *
     * 优先从 AgentRTProp.getDgSpace().getRepoRoot() 读取配置值做精确剥离；
     * 如果 repoRoot 未配置或 session.directory 不包含 repoRoot，
     * 则 fallback 到按 /dgspace/ 段截取（兼容无配置场景）。
     *
     * 例如（repoRoot = "/Users/kami/workspace/ihs_agtjava/dgspace"）：
     * - "/Users/kami/workspace/ihs_agtjava/dgspace/wspace" → "/wspace"
     * - "F:\\2026\\mdt\\ihs_agtjava\\dgspace\\wspace" → "/wspace"
     * - "/Users/kami/workspace/ihs_agtjava/dgspace/agents/mdtms" → "/agents/mdtms"
     */
    private static String stripRepoRoot(String path) {
        String normalized = path.replace('\\', '/');

        // 优先：用配置的 repoRoot 精确剥离
        String repoRoot = getRepoRoot();
        if (repoRoot != null && !repoRoot.isBlank()) {
            String normalizedRoot = repoRoot.replace('\\', '/');
            // 确保 repoRoot 以 / 结尾做前缀匹配（否则 /dgspace 会匹配 /dgspace-ws）
            String prefix = normalizedRoot.endsWith("/") ? normalizedRoot : normalizedRoot + "/";
            if (normalized.startsWith(prefix)) {
                String interior = normalized.substring(prefix.length());
                return interior.isEmpty() ? "" : "/" + interior;
            }
            // session.directory 可能恰好等于 repoRoot 本身（无子路径）
            if (normalized.equals(normalizedRoot)) {
                return "";
            }
        }

        // Fallback：路径中含 /dgspace/ 段时截取其内部部分（兼容无配置场景）
        int dgSpaceIdx = normalized.indexOf("/dgspace/");
        if (dgSpaceIdx >= 0) {
            String interior = normalized.substring(dgSpaceIdx + "/dgspace/".length());
            return interior.isEmpty() ? "" : "/" + interior;
        }

        if (normalized.endsWith("/dgspace")) {
            return "";
        }

        // 不含 dgspace 的路径 — 原样返回
        return normalized;
    }

    /** 读取 dgspace.repoRoot 配置，避免在 static 初始化阶段访问导致 NPE */
    private static String getRepoRoot() {
        try {
            AgentRTProp prop = AgentRTProp.INSTANCE;
            if (prop != null && prop.getDgSpace() != null) {
                return prop.getDgSpace().getRepoRoot();
            }
        } catch (Exception e) {
            // AgentRTProp 未初始化时忽略，走 fallback
        }
        return null;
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

    // --- 向后兼容旧 API ---

    /** @deprecated use GLOBAL */
    public static String storageGlobal() {
        return GLOBAL;
    }

    /** @deprecated scope 不再需要 normalize，直接返回 */
    public static String normalize(String scope) {
        return scope != null ? scope : GLOBAL;
    }

    /** @deprecated 从 AgentInfo.options 中提取 dirId 来 resolve scope */
    public static String resolveFromAgent(com.winning.ihs.agentrt.core.agents.AgentInfo agent) {
        if (agent == null) return GLOBAL;
        java.util.Map<String, Object> opts = agent.getOptions();
        if (opts != null) {
            Object dirId = opts.get(OPTION_DGSPACE_AGENT_ID);
            if (dirId instanceof String s && !s.isBlank()) {
                return "agent:" + s.trim();
            }
        }
        String name = agent.getName();
        return fallback(name);
    }
}
