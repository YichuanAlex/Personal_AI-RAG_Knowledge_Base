package com.winning.ihs.agentrt.core.config;

/**
 * 数字空间全局配置 — 对应 YAML dgspace 段。
 */
public class DgSpaceConfig {
    private String repoRoot = "avatar-spaces/repos";
    private DgSpaceSyncConfig sync = new DgSpaceSyncConfig();
    /** 平台单仓 Git（repo_root 一次 clone/pull，内含 system/agents/groups）。 */
    private PlatformRepoConfig platform = new PlatformRepoConfig();
    private DgSpaceRepoConfig system = new DgSpaceRepoConfig();
    private DgSpaceRepoConfig agents = new DgSpaceRepoConfig();
    private DgSpaceRepoConfig groups = new DgSpaceRepoConfig();
    private DgSpaceDoppelRepoConfig doppel = new DgSpaceDoppelRepoConfig();
    private AvatarAuthConfig auth;

    /**
     * 数字空间是否已配置 — git 模式（repos URL）或 disk/local-only 模式（repoRoot 本地路径）。
     */
    public boolean isConfigured() {
        return isLocalConfigured() || isPlatformGitConfigured() || agents.isConfigured()
                || groups.isConfigured() || doppel.isConfigured() || system.isConfigured();
    }

    /** 平台 Git 是否已配置（新 platform 段或 legacy system/agents/groups URL）。 */
    public boolean isPlatformGitConfigured() {
        if (platform != null && platform.isConfigured()) {
            return true;
        }
        return hasGitUrl(system) || hasGitUrl(agents) || hasGitUrl(groups);
    }

    private static boolean hasGitUrl(DgSpaceRepoConfig repo) {
        return repo != null && repo.isEnabled()
                && repo.getUrl() != null && !repo.getUrl().isBlank();
    }

    /** Disk/local-only 模式：repoRoot 已设（无需 git URL）。 */
    public boolean isLocalConfigured() {
        return repoRoot != null && !repoRoot.isBlank();
    }

    public String getRepoRoot() { return repoRoot; }
    public void setRepoRoot(String repoRoot) { this.repoRoot = repoRoot; }
    public DgSpaceSyncConfig getSync() { return sync; }
    public void setSync(DgSpaceSyncConfig sync) { this.sync = sync; }
    public PlatformRepoConfig getPlatform() { return platform; }
    public void setPlatform(PlatformRepoConfig platform) { this.platform = platform; }
    public DgSpaceRepoConfig getSystem() { return system; }
    public void setSystem(DgSpaceRepoConfig system) { this.system = system; }
    public DgSpaceRepoConfig getAgents() { return agents; }
    public void setAgents(DgSpaceRepoConfig agents) { this.agents = agents; }
    public DgSpaceRepoConfig getGroups() { return groups; }
    public void setGroups(DgSpaceRepoConfig groups) { this.groups = groups; }
    public DgSpaceDoppelRepoConfig getDoppel() { return doppel; }
    public void setDoppel(DgSpaceDoppelRepoConfig doppel) { this.doppel = doppel; }
    public AvatarAuthConfig getAuth() { return auth; }
    public void setAuth(AvatarAuthConfig auth) { this.auth = auth; }
}
