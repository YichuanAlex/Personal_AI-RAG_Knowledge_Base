package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.core.config.RestAuthIngressConfig;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import java.util.LinkedHashMap;
import java.util.Map;

/** 从 Cookie / Authorization / 自定义头解析 REST 登录态 */
public final class RestAuthIngressParser {

    private RestAuthIngressParser() {}

    public static RestAuthIngressPayload parse(HttpServletRequest request) {
        RestAuthIngressConfig cfg = ingressConfig();
        if (cfg == null || !cfg.isActive()) {
            return empty();
        }
        String token = null;
        if (cfg.useHeader() && cfg.isAuthorizationHeader()) {
            token = firstNonBlank(token, readAuthorizationHeader(request));
        }
        if (cfg.useCookie()) {
            token = firstNonBlank(token, readCookieToken(request, cfg));
        }
        if (token == null || token.isBlank()) {
            return empty();
        }
        token = RestAuthProvider.normalizeBearer(token);
        Long expire = RestAuthJwtHelper.parseExpireEpochMs(token);
        RestAuthConfig defaults = AgentRTProp.INSTANCE.getRest().getAuth();
        String userCode = headerOrBlank(request, cfg.getHeaderUserCode());
        String loginUrl = firstNonBlank(
                headerOrBlank(request, cfg.getHeaderLoginUrl()),
                defaults.getLoginUrl());
        String currentOrgId = firstNonBlank(
                headerOrBlank(request, cfg.getHeaderCurrentOrgId()),
                defaults.getCurrentOrgId());
        String orgName = firstNonBlank(
                headerOrBlank(request, cfg.getHeaderOrgName()),
                defaults.getOrgName());
        String hospitalSoid = firstNonBlank(
                headerOrBlank(request, cfg.getHeaderHospitalSoid()),
                defaults.getHospitalSoid());
        String hospitalAreaId = firstNonBlank(
                headerOrBlank(request, cfg.getHeaderHospitalAreaId()),
                defaults.getHospitalAreaId());
        return new RestAuthIngressPayload(
                token, userCode, loginUrl, currentOrgId, orgName, hospitalSoid, hospitalAreaId, expire);
    }

    private static RestAuthIngressConfig ingressConfig() {
        return AgentRTProp.INSTANCE.getRest().getAuth().getIngress();
    }

    private static RestAuthIngressPayload empty() {
        return new RestAuthIngressPayload(null, null, null, null, null, null, null, null);
    }

    private static String readAuthorizationHeader(HttpServletRequest request) {
        String auth = request.getHeader("Authorization");
        if (auth != null && !auth.isBlank()) {
            return auth.trim();
        }
        return null;
    }

    private static String readCookieToken(HttpServletRequest request, RestAuthIngressConfig cfg) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null || cookies.length == 0) {
            return null;
        }
        Map<String, String> byName = new LinkedHashMap<>();
        for (Cookie cookie : cookies) {
            if (cookie != null && cookie.getName() != null && cookie.getValue() != null) {
                byName.put(cookie.getName(), cookie.getValue());
            }
        }
        for (String name : cfg.getCookieNames()) {
            String value = byName.get(name);
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private static String headerOrBlank(HttpServletRequest request, String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        String v = request.getHeader(name);
        return v != null && !v.isBlank() ? v.trim() : "";
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a.trim();
        }
        if (b != null && !b.isBlank()) {
            return b.trim();
        }
        return "";
    }
}
