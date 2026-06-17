package com.winning.ihs.agentrt.core.config;

/**
 * 数字空间全局配置 — 对应 YAML dgspace 段。
 */
public class DgSpaceConfig {
    private String repoRoot = "avatar-spaces/repos";
    private DgSpaceSyncConfig sync = new DgSpaceSyncConfig();
    private DgSpaceRepoConfig system = new DgSpaceRepoConfig();
    private DgSpaceRepoConfig agents = new DgSpaceRepoConfig();
    private DgSpaceDoppelRepoConfig doppel = new DgSpaceDoppelRepoConfig();
    private AvatarAuthConfig auth;

    /**
     * 数字空间是否已配置 — git 模式（repos URL）或 disk/local-only 模式（repoRoot 本地路径）。
     * <p>disk 模式下仅设 repo-root 不配 git URL 时，仍应视为 configured，
     * 否则 {@code DgSpaceRuntimeContext.resolve()} 会因 isConfigured()==false 而返回 Optional.empty()，
     * 导致 materialsRoot 未绑定、workspace 回退到 .run/data。
     */
    public boolean isConfigured() {
        return isLocalConfigured() || agents.isConfigured() || doppel.isConfigured() || system.isConfigured();
    }

    /** Disk/local-only 模式：repoRoot 已设（无需 git URL）。 */
    public boolean isLocalConfigured() {
        return repoRoot != null && !repoRoot.isBlank();
    }

    public String getRepoRoot() { return repoRoot; }
    public void setRepoRoot(String repoRoot) { this.repoRoot = repoRoot; }
    public DgSpaceSyncConfig getSync() { return sync; }
    public void setSync(DgSpaceSyncConfig sync) { this.sync = sync; }
    public DgSpaceRepoConfig getSystem() { return system; }
    public void setSystem(DgSpaceRepoConfig system) { this.system = system; }
    public DgSpaceRepoConfig getAgents() { return agents; }
    public void setAgents(DgSpaceRepoConfig agents) { this.agents = agents; }
    public DgSpaceDoppelRepoConfig getDoppel() { return doppel; }
    public void setDoppel(DgSpaceDoppelRepoConfig doppel) { this.doppel = doppel; }
    public AvatarAuthConfig getAuth() { return auth; }
    public void setAuth(AvatarAuthConfig auth) { this.auth = auth; }
}
