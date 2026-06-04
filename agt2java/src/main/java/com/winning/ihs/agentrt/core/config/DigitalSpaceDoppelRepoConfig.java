package com.winning.ihs.agentrt.core.config;

/**
 * 数字空间用户分身仓（doppel）配置 — 按 user_code 派生 Git URL。
 */
public class DigitalSpaceDoppelRepoConfig {
    private boolean enabled = true;
    private String baseUrl;
    private String urlTemplate = "{base}/doppel-{usercode}-repo.git";
    private String branch = "main";
    private String local = "doppel";

    public boolean isConfigured() {
        return enabled && baseUrl != null && !baseUrl.isBlank();
    }

    public String resolveUrl(String userId) {
        String base = baseUrl.replaceAll("/$", "");
        String userCode = com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceUserResolver.resolveUserCode(userId);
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
