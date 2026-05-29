package com.winning.ihs.agentrt.core.memory;

/**
 * 记忆域管理 — Phase 7-2/7-3。
 *
 * 域隔离规则：
 *  - 主域: directory="memory", userId=具体用户 → 用户私有
 *  - Agent域: directory="/agent-{taskId}/" → Sub-Agent独立域
 *  - 分身域: directory="/avatar-{id}/" → 临时域，结束后搬运至主域
 *  - 团队域: directory="/team/{teamName}/", userId=null → 组内可见
 */
public class MemoryDomain {

    // ── Agent域 ──

    /** Agent独立域路径 — "/agent-{taskId}/" */
    public static String agentDirectory(String taskId) {
        if (taskId == null || taskId.isEmpty()) return "memory";
        return "/agent-" + taskId + "/";
    }

    // ── Avatar(分身)域 ──

    /** 分身临时域路径 — "/avatar-{avatarId}/" */
    public static String avatarDirectory(String avatarId, String userId) {
        if (avatarId == null || avatarId.isEmpty()) return "memory";
        return "/avatar-" + avatarId + "/";
    }

    /** 搬运计划：从avatar临时域→主域 */
    public static MigrationPlan migratePlan(String fromDirectory, String toDirectory, String userId) {
        return new MigrationPlan(fromDirectory, toDirectory, userId);
    }

    /** 路径转换：avatar域路径去掉avatar前缀→主域路径 */
    public static String transformPath(String path) {
        if (path == null) return path;
        // 去掉 /avatar-xxx/ 前缀
        if (path.startsWith("/avatar-")) {
            int slashIdx = path.indexOf("/", 1); // 第二个 /
            if (slashIdx > 0) {
                return path.substring(slashIdx + 1);
            }
        }
        return path;
    }

    // ── 团队域 ──

    /** 团队域路径 — "/team/{teamName}/" */
    public static String teamDirectory(String teamName) {
        if (teamName == null || teamName.isEmpty()) return "/team/default/";
        return "/team/" + teamName + "/";
    }

    /** 判断是否为团队域(组内共享) */
    public static boolean isTeamDirectory(String directory) {
        if (directory == null) return false;
        return directory.startsWith("/team/");
    }

    /** 团队共享配置 — userId=null表示组内可见 */
    public static TeamShareConfig teamShareConfig(String teamName) {
        return new TeamShareConfig(teamDirectory(teamName), null, true);
    }

    // ── 域验证 ──

    /** 验证域路径是否合法 */
    public static boolean isValidDirectory(String directory) {
        if (directory == null || directory.isEmpty()) return false;
        if (directory.contains("..")) return false; // 防止路径穿越
        if (directory.contains("/etc/") || directory.contains("/proc/")) return false;
        return true;
    }

    // ── Inner Classes ──

    /** 搬运计划 */
    public static class MigrationPlan {
        private final String fromDirectory;
        private final String toDirectory;
        private final String userId;

        public MigrationPlan(String fromDirectory, String toDirectory, String userId) {
            this.fromDirectory = fromDirectory;
            this.toDirectory = toDirectory;
            this.userId = userId;
        }

        public String getFromDirectory() { return fromDirectory; }
        public String getToDirectory() { return toDirectory; }
        public String getUserId() { return userId; }
    }

    /** 团队共享配置 */
    public static class TeamShareConfig {
        private final String directory;
        private final String userId;
        private final boolean shared;

        public TeamShareConfig(String directory, String userId, boolean shared) {
            this.directory = directory;
            this.userId = userId;
            this.shared = shared;
        }

        public String getDirectory() { return directory; }
        public String getUserId() { return userId; }
        public boolean isShared() { return shared; }
    }
}