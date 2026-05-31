package com.winning.ihs.agentrt.core.config;

/**
 * 数字空间用户仓配置 — 按 username 派生 Git URL。
 */
public class DigitalSpaceUsersRepoConfig {
    private boolean enabled = true;
    private String baseUrl;
    private String urlTemplate = "{base}/user-{username}-repo.git";
    private String branch = "main";
    private String local = "users";

    public boolean isConfigured() {
        return enabled && baseUrl != null && !baseUrl.isBlank();
    }

    public String resolveUrl(String userId) {
        String base = baseUrl.replaceAll("/$", "");
        String username = com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceUserResolver.resolveUsername(userId);
        return urlTemplate
                .replace("{base}", base)
                .replace("{username}", username)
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
