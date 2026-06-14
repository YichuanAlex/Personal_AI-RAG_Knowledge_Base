package com.winning.ihs.agentrt.core.config;

/** Rest 登录参数模型 — loginUrl 为 WiNEX host 根（如 http://host），Portal /base 由后端拼接 */
public class RestAuthConfig {
    private boolean enabled = false;
    private boolean autoLogin = false;
    private String loginUrl = "";
    private String username = "";
    private String password = "";
    private String currentOrgId = "";
    private String orgName = "";
    private String hospitalSoid = "";
    private String hospitalAreaId = "";
    /** 静态 Bearer/access_token；非空时优先于 autoLogin */
    private String token = "";
    private int loginTimeoutMs = 15_000;
    /** true 时 username/password 为明文，登录前按 Portal 规则 AES 加密 */
    private boolean plaintextCredentials = true;
    /** Cookie / Header 入站同步（Winex 同源嵌入） */
    private RestAuthIngressConfig ingress = new RestAuthIngressConfig();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isAutoLogin() { return autoLogin; }
    public void setAutoLogin(boolean autoLogin) { this.autoLogin = autoLogin; }
    public String getLoginUrl() { return loginUrl; }
    public void setLoginUrl(String loginUrl) { this.loginUrl = loginUrl != null ? loginUrl : ""; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username != null ? username : ""; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password != null ? password : ""; }
    public String getCurrentOrgId() { return currentOrgId; }
    public void setCurrentOrgId(String currentOrgId) { this.currentOrgId = currentOrgId != null ? currentOrgId : ""; }
    public String getOrgName() { return orgName; }
    public void setOrgName(String orgName) { this.orgName = orgName != null ? orgName : ""; }
    public String getHospitalSoid() { return hospitalSoid; }
    public void setHospitalSoid(String hospitalSoid) { this.hospitalSoid = hospitalSoid != null ? hospitalSoid : ""; }
    public String getHospitalAreaId() { return hospitalAreaId; }
    public void setHospitalAreaId(String hospitalAreaId) { this.hospitalAreaId = hospitalAreaId != null ? hospitalAreaId : ""; }
    public String getToken() { return token; }
    public void setToken(String token) { this.token = token != null ? token : ""; }
    public int getLoginTimeoutMs() { return loginTimeoutMs; }
    public void setLoginTimeoutMs(int loginTimeoutMs) { this.loginTimeoutMs = loginTimeoutMs; }
    public boolean isPlaintextCredentials() { return plaintextCredentials; }
    public void setPlaintextCredentials(boolean plaintextCredentials) { this.plaintextCredentials = plaintextCredentials; }

    public boolean hasStaticToken() {
        return token != null && !token.isBlank();
    }

    public boolean hasLoginCredentials() {
        return loginUrl != null && !loginUrl.isBlank()
                && username != null && !username.isBlank()
                && password != null && !password.isBlank();
    }

    public RestAuthIngressConfig getIngress() { return ingress; }
    public void setIngress(RestAuthIngressConfig ingress) {
        this.ingress = ingress != null ? ingress : new RestAuthIngressConfig();
    }
}
