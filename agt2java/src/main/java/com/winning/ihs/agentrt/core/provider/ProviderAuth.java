package com.winning.ihs.agentrt.core.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.provider.AuthModels.*;
import org.springframework.stereotype.Component;

import java.util.*;

/**
    * Provider 认证组件 — Spring @Component，管理 API Key 和 OAuth 认证流程
    * 委托给 ProviderAuthManager 处理具体的认证逻辑
 */
@Component
public class ProviderAuth {

    private static final Logger log = LoggerFactory.getLogger(ProviderAuth.class);

    public Map<String, List<AuthMethod>> methods() {
        Map<String, List<AuthMethod>> result = ProviderAuthManager.INSTANCE.getAllAuthMethods();
        log.info("Auth methods retrieved for " + result.size() + " providers");
        return result;
    }

    public List<AuthMethod> methods(String providerID) {
        return ProviderAuthManager.INSTANCE.getAuthMethods(providerID);
    }

    public OAuthAuthorization authorize(String providerID, int method) {
        List<AuthMethod> authMethods = ProviderAuthManager.INSTANCE.getAuthMethods(providerID);
        if (method < 0 || method >= authMethods.size()) {
            log.warn("Invalid auth method index " + method + " for provider " + providerID);
            return null;
        }

        AuthMethod authMethod = authMethods.get(method);
        if (!"oauth".equals(authMethod.type())) {
            log.info("Auth method " + method + " for provider " + providerID + " is not OAuth type");
            return null;
        }

        String authFlowMethod = "code";
        OAuthAuthorization authorization = ProviderAuthManager.INSTANCE.buildAuthorizeUrl(providerID, authFlowMethod);

        if (authorization == null) {
            log.warn("No OAuth configuration found for provider " + providerID);
        } else {
            log.info("OAuth authorize initiated for " + providerID + ": method=" + authorization.method());
        }

        return authorization;
    }

    public OAuthAuthorization authorize(String providerID, String method) {
        OAuthAuthorization authorization = ProviderAuthManager.INSTANCE.buildAuthorizeUrl(providerID, method);

        if (authorization == null) {
            log.warn("No OAuth configuration found for provider " + providerID);
        } else {
            log.info("OAuth authorize initiated for " + providerID + ": method=" + authorization.method());
        }

        return authorization;
    }

    public OAuthCallbackResult callback(String providerID, String code, String state) {
        OAuthCallbackResult result = ProviderAuthManager.INSTANCE.handleCallback(providerID, code, state);

        if (!result.success()) {
            if (result.error() != null && result.error().contains("No pending OAuth")) {
                log.warn("OAuth callback: no pending OAuth for provider " + providerID);
            } else if (result.error() != null && result.error().contains("Missing authorization code")) {
                log.warn("OAuth callback: missing code for provider " + providerID);
            } else {
                log.warn("OAuth callback failed for provider " + providerID + ": " + result.error());
            }
        } else {
            log.info("OAuth callback succeeded for provider " + providerID);
        }

        return result;
    }

    public void api(String providerID, String key) {
        ProviderAuthManager.INSTANCE.setApiKey(providerID, key);
        log.info("API key auth set for provider " + providerID);
    }

    public List<AuthStatus> getAuthStatuses() {
        return ProviderAuthManager.INSTANCE.getAllAuthStatuses();
    }

    public AuthStatus getAuthStatus(String providerID) {
        return ProviderAuthManager.INSTANCE.getAuthStatus(providerID);
    }

    public void clearAuth(String providerID) {
        ProviderAuthManager.INSTANCE.clearAuth(providerID);
        log.info("Auth cleared for provider " + providerID);
    }
}