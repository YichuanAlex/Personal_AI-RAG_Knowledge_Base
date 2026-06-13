package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.RestAuthConfig;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** 会话级 REST 认证运行时快照 — 仅存于 {@link SessionRestAuthService} 内存 cache */
public class SessionRestAuthContext {

    private String loginUrl = "";
    private String username = "";
    private String password = "";
    private boolean plaintextCredentials = true;
    private int loginTimeoutMs = 15_000;
    private String currentOrgId = "";
    private String orgName = "";
    private String hospitalSoid = "";
    private String hospitalAreaId = "";
    private String bearerToken = "";
    private Long expireTimeEpochMs;
    private String userCode = "";
    private String employeeId = "";
    private long loggedInAt;
    /** login=POST /rest_auth；ingress=Cookie/Header 同步 */
    private String authSource = "";

    public RestAuthConfig toRestAuthConfig() {
        RestAuthConfig auth = new RestAuthConfig();
        auth.setEnabled(true);
        auth.setAutoLogin(true);
        auth.setLoginUrl(loginUrl);
        auth.setUsername(username);
        auth.setPassword(password);
        auth.setPlaintextCredentials(plaintextCredentials);
        auth.setLoginTimeoutMs(loginTimeoutMs);
        auth.setCurrentOrgId(currentOrgId);
        auth.setOrgName(orgName);
        auth.setHospitalSoid(hospitalSoid);
        auth.setHospitalAreaId(hospitalAreaId);
        return auth;
    }

    public boolean hasBearerToken() {
        return bearerToken != null && !bearerToken.isBlank();
    }

    /** 与 Winex 一致：有 token 且未过期 */
    public boolean hasValidAuth() {
        return hasBearerToken() && !isTokenExpiring();
    }

    public boolean isTokenExpiring() {
        if (expireTimeEpochMs == null || expireTimeEpochMs <= 0) {
            return false;
        }
        return Instant.now().toEpochMilli() >= expireTimeEpochMs;
    }

    public boolean hasLoginCredentials() {
        return loginUrl != null && !loginUrl.isBlank()
                && username != null && !username.isBlank()
                && password != null && !password.isBlank();
    }

    /** API 返回给前端 — 不含 token/密码 */
    public Map<String, String> publicView() {
        Map<String, String> view = new LinkedHashMap<>();
        view.put("status", hasValidAuth() ? "logged_in" : "logged_out");
        if (userCode != null && !userCode.isBlank()) {
            view.put("userCode", userCode);
        }
        if (expireTimeEpochMs != null && expireTimeEpochMs > 0) {
            view.put("expireTime", Instant.ofEpochMilli(expireTimeEpochMs).toString());
        }
        if (loginUrl != null && !loginUrl.isBlank()) {
            view.put("loginUrl", loginUrl);
        }
        if (currentOrgId != null && !currentOrgId.isBlank()) {
            view.put("currentOrgId", currentOrgId);
        }
        if (orgName != null && !orgName.isBlank()) {
            view.put("orgName", orgName);
        }
        return view;
    }

    public String getLoginUrl() { return loginUrl; }
    public void setLoginUrl(String loginUrl) { this.loginUrl = loginUrl != null ? loginUrl : ""; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username != null ? username : ""; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password != null ? password : ""; }
    public boolean isPlaintextCredentials() { return plaintextCredentials; }
    public void setPlaintextCredentials(boolean plaintextCredentials) { this.plaintextCredentials = plaintextCredentials; }
    public int getLoginTimeoutMs() { return loginTimeoutMs; }
    public void setLoginTimeoutMs(int loginTimeoutMs) { this.loginTimeoutMs = loginTimeoutMs; }
    public String getCurrentOrgId() { return currentOrgId; }
    public void setCurrentOrgId(String currentOrgId) { this.currentOrgId = currentOrgId != null ? currentOrgId : ""; }
    public String getOrgName() { return orgName; }
    public void setOrgName(String orgName) { this.orgName = orgName != null ? orgName : ""; }
    public String getHospitalSoid() { return hospitalSoid; }
    public void setHospitalSoid(String hospitalSoid) { this.hospitalSoid = hospitalSoid != null ? hospitalSoid : ""; }
    public String getHospitalAreaId() { return hospitalAreaId; }
    public void setHospitalAreaId(String hospitalAreaId) { this.hospitalAreaId = hospitalAreaId != null ? hospitalAreaId : ""; }
    public String getBearerToken() { return bearerToken; }
    public void setBearerToken(String bearerToken) {
        this.bearerToken = RestAuthProvider.normalizeBearer(bearerToken);
    }
    public Long getExpireTimeEpochMs() { return expireTimeEpochMs; }
    public void setExpireTimeEpochMs(Long expireTimeEpochMs) { this.expireTimeEpochMs = expireTimeEpochMs; }
    public String getUserCode() { return userCode; }
    public void setUserCode(String userCode) { this.userCode = userCode != null ? userCode : ""; }
    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId != null ? employeeId : ""; }
    public long getLoggedInAt() { return loggedInAt; }
    public void setLoggedInAt(long loggedInAt) { this.loggedInAt = loggedInAt; }
    public String getAuthSource() { return authSource; }
    public void setAuthSource(String authSource) { this.authSource = authSource != null ? authSource : ""; }
    public boolean isIngressAuth() { return "ingress".equalsIgnoreCase(authSource); }
}
