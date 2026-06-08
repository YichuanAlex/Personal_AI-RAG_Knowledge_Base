package com.winning.ihs.agentrt.core.config;

/**
    * 数字空间全局配置 — 对应 YAML dgspace 段
 */
public class DgSpaceConfig {
    private String repoRoot = "avatar-spaces/repos";
    private DgSpaceSyncConfig sync = new DgSpaceSyncConfig();
    private DgSpaceRepoConfig system = new DgSpaceRepoConfig();
    private DgSpaceRepoConfig agents = new DgSpaceRepoConfig();
    private DgSpaceDoppelRepoConfig doppel = new DgSpaceDoppelRepoConfig();
    private AvatarAuthConfig auth;

    public boolean isConfigured() {
        return agents.isConfigured() || doppel.isConfigured() || system.isConfigured();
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
