package com.winning.ihs.agentrt.core.config;

/**
 * 数字空间用户分身仓（doppel）配置 — 按 user_code 派生 Git URL。
 */
public class DgSpaceDoppelRepoConfig {
    private boolean enabled = true;
    private String baseUrl;
    private String urlTemplate = "{base}/doppel-{usercode}-repo.git";
    private String branch = "main";
    private String local = "doppel";

    /** 是否已配置 — Git 模式需 baseUrl，disk/local-only 模式只需 local 子目录名。 */
    public boolean isConfigured() {
        if (!enabled) return false;
        // Git 模式：baseUrl 必须非空
        if (baseUrl != null && !baseUrl.isBlank()) return true;
        // Disk/local-only 模式：local 子目录名非空（如 "doppel"）
        return local != null && !local.isBlank();
    }

    public String resolveUrl(String userId) {
        String base = baseUrl.replaceAll("/$", "");
        String userCode = com.winning.ihs.agentrt.core.dgspace.DgSpaceUserResolver.resolveUserCode(userId);
        return urlTemplate
                .replace("{base}", base)
                .replace("{usercode}", userCode)
                .replace("{username}", userCode)
                .replace("{userId}", userId != null ? userId : "");
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    public String getUrlTemplate() { return urlTemplate; }
    public void setUrlTemplate(String urlTemplate) { this.urlTemplate = urlTemplate; }
    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }
    public String getLocal() { return local; }
    public void setLocal(String local) { this.local = local; }
}
