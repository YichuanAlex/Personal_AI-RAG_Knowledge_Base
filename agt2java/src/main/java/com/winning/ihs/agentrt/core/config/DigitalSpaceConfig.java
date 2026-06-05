package com.winning.ihs.agentrt.core.config;

/**
 * 数字空间全局配置 — 对应 PRD digital_space 段。
 */
public class DigitalSpaceConfig {
    private String repoRoot = "avatar-spaces/repos";
    private DigitalSpaceSyncConfig sync = new DigitalSpaceSyncConfig();
    private DigitalSpaceRepoConfig system = new DigitalSpaceRepoConfig();
    private DigitalSpaceRepoConfig agents = new DigitalSpaceRepoConfig();
    private DigitalSpaceDoppelRepoConfig doppel = new DigitalSpaceDoppelRepoConfig();
    private AvatarAuthConfig auth;

    public boolean isConfigured() {
        return agents.isConfigured() || doppel.isConfigured() || system.isConfigured();
    }

    public String getRepoRoot() { return repoRoot; }
    public void setRepoRoot(String repoRoot) { this.repoRoot = repoRoot; }
    public DigitalSpaceSyncConfig getSync() { return sync; }
    public void setSync(DigitalSpaceSyncConfig sync) { this.sync = sync; }
    public DigitalSpaceRepoConfig getSystem() { return system; }
    public void setSystem(DigitalSpaceRepoConfig system) { this.system = system; }
    public DigitalSpaceRepoConfig getAgents() { return agents; }
    public void setAgents(DigitalSpaceRepoConfig agents) { this.agents = agents; }
    public DigitalSpaceDoppelRepoConfig getDoppel() { return doppel; }
    public void setDoppel(DigitalSpaceDoppelRepoConfig doppel) { this.doppel = doppel; }
    public AvatarAuthConfig getAuth() { return auth; }
    public void setAuth(AvatarAuthConfig auth) { this.auth = auth; }
}
