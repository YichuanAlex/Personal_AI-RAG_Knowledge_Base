package com.winning.ihs.agentrt.core.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * REST 登录态入站配置 — 从 Cookie / 请求头同步到 SessionRestAuthService 运行时 cache。
 * mode: off | cookie | header | both
 */
public class RestAuthIngressConfig {

    private String mode = "off";
    private List<String> cookieNames = new ArrayList<>(List.of(
            "access_token", "accessToken", "Authorization", "token", "Bearer"));
    private boolean authorizationHeader = true;
    private String headerUserCode = "X-Winex-User-Code";
    private String headerCurrentOrgId = "X-Winex-Current-Org-Id";
    private String headerOrgName = "X-Winex-Org-Name";
    private String headerHospitalSoid = "X-Winex-Hospital-Soid";
    private String headerHospitalAreaId = "X-Winex-Hospital-Area-Id";
    private String headerLoginUrl = "X-Winex-Login-Url";

    public boolean isActive() {
        return !"off".equalsIgnoreCase(normalizedMode());
    }

    public boolean useCookie() {
        String m = normalizedMode();
        return "cookie".equals(m) || "both".equals(m);
    }

    public boolean useHeader() {
        String m = normalizedMode();
        return "header".equals(m) || "both".equals(m);
    }

    public String normalizedMode() {
        return mode == null || mode.isBlank() ? "off" : mode.trim().toLowerCase(Locale.ROOT);
    }

    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode != null ? mode : "off"; }
    public List<String> getCookieNames() { return cookieNames; }
    public void setCookieNames(List<String> cookieNames) {
        this.cookieNames = cookieNames != null && !cookieNames.isEmpty()
                ? new ArrayList<>(cookieNames) : new ArrayList<>();
    }
    public boolean isAuthorizationHeader() { return authorizationHeader; }
    public void setAuthorizationHeader(boolean authorizationHeader) { this.authorizationHeader = authorizationHeader; }
    public String getHeaderUserCode() { return headerUserCode; }
    public void setHeaderUserCode(String headerUserCode) { this.headerUserCode = nullToEmpty(headerUserCode); }
    public String getHeaderCurrentOrgId() { return headerCurrentOrgId; }
    public void setHeaderCurrentOrgId(String headerCurrentOrgId) { this.headerCurrentOrgId = nullToEmpty(headerCurrentOrgId); }
    public String getHeaderOrgName() { return headerOrgName; }
    public void setHeaderOrgName(String headerOrgName) { this.headerOrgName = nullToEmpty(headerOrgName); }
    public String getHeaderHospitalSoid() { return headerHospitalSoid; }
    public void setHeaderHospitalSoid(String headerHospitalSoid) { this.headerHospitalSoid = nullToEmpty(headerHospitalSoid); }
    public String getHeaderHospitalAreaId() { return headerHospitalAreaId; }
    public void setHeaderHospitalAreaId(String headerHospitalAreaId) { this.headerHospitalAreaId = nullToEmpty(headerHospitalAreaId); }
    public String getHeaderLoginUrl() { return headerLoginUrl; }
    public void setHeaderLoginUrl(String headerLoginUrl) { this.headerLoginUrl = nullToEmpty(headerLoginUrl); }

    private static String nullToEmpty(String s) {
        return s != null ? s : "";
    }
}
