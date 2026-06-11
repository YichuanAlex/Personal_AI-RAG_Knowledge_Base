package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.core.provider.ProviderAuthManager;
import com.winning.ihs.agentrt.core.provider.AuthModels.AuthMethod;
import com.winning.ihs.agentrt.core.provider.AuthModels.OAuthAuthorization;
import com.winning.ihs.agentrt.core.provider.AuthModels.OAuthCallbackResult;
import com.winning.ihs.agentrt.base.service.ProviderService;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Provider HTTP routes — mirrors TS ProviderRoute.ts 1:1.
 *
 * Routes mounted at /agentrt/provider:
 * - GET /                          → list providers (provider.list)
 * - GET /auth                      → get auth methods for all providers (provider.auth)
 * - POST /{providerID}/oauth/authorize → initiate OAuth authorization (provider.oauth.authorize)
 * - POST /{providerID}/oauth/callback   → handle OAuth callback (provider.oauth.callback)
 */
@RestController
@RequestMapping("/provider")
public class ProviderController {
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(ProviderController.class);

    /**
     * GET /provider — 列出所有 Provider 及其模型详情
     */
    @GetMapping
    public Result<Map<String, Object>> listProviders(
            @RequestParam(required = false) String type) {
        var providers = ProviderService.INSTANCE.listProviders();

        // 构建 providers 数组：每个 provider 含 id, name, models, connected
        List<Map<String, Object>> all = providers.stream()
                .map(p -> {
                    Map<String, Object> info = new java.util.LinkedHashMap<>();
                    info.put("id", p.id);
                    info.put("name", p.name);
                    // 将 List<ModelInfo> 转为 Map<key, {id, name}> 格式
                    Map<String, Object> modelsMap = new java.util.LinkedHashMap<>();
                    for (var m : p.models) {
                        Map<String, Object> modelObj = new java.util.LinkedHashMap<>();
                        modelObj.put("id", m.id);
                        if (m.name != null) modelObj.put("name", m.name);
                        modelsMap.put(m.key, modelObj);
                    }
                    info.put("models", modelsMap);
                    info.put("connected", p.connected);
                    return info;
                })
                .toList();

        // 收集已连接的 provider ID 列表和默认模型映射
        List<String> connected = new ArrayList<>();
        Map<String, String> defaultModels = new java.util.LinkedHashMap<>();
        for (var p : providers) {
            if (p.connected) connected.add(p.id);
        }

        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("all", all);
        result.put("default", defaultModels);
        result.put("connected", connected);
        return Result.success(result);
    }

    /**
     * Get auth methods for all providers — mirrors TS ProviderRoute.registerAuthMethodsRoute (GET /auth).
     *
     * Returns a map of providerID → list of AuthMethod (type + label),
     * aligning with TS ProviderAuth.methods() output.
     */
    @GetMapping("/auth")
    public Result<Map<String, List<AuthMethod>>> getAuthMethods() {
        Map<String, List<AuthMethod>> methods = ProviderAuthManager.INSTANCE.getAllAuthMethods();
        return Result.success(methods);
    }

    /**
     * Initiate OAuth authorization for a provider — mirrors TS ProviderRoute.registerOAuthAuthorizeRoute.
     *
     * POST /{providerID}/oauth/authorize (operationId: provider.oauth.authorize)
     *
     * Request body: { "method": number } (TS uses method index; Java uses "code"/"auto" string)
     *
     * Flow:
     * 1. Get OAuth config for the provider (clientId, authUrl, scopes, etc.)
     * 2. Build authorization URL with state, redirect_uri, etc.
     * 3. Store pending OAuth state for callback validation
     * 4. Return OAuthAuthorization { url, method, instructions }
     */
    @PostMapping("/{providerID}/oauth/authorize")
    public Result<Map<String, Object>> oauthAuthorize(
            @PathVariable String providerID,
            @RequestBody(required = false) Map<String, Object> body) {

        // Resolve auth method: TS uses numeric index, Java uses string "code"/"auto"
        // Default to "code" (standard OAuth code flow)
        String method = "code";
        if (body != null && body.containsKey("method")) {
            Object methodObj = body.get("method");
            if (methodObj instanceof Number) {
                // TS sends method as index: 0 → first auth method
                // Resolve from provider's auth methods list
                List<AuthMethod> authMethods = ProviderAuthManager.INSTANCE.getAuthMethods(providerID);
                int idx = ((Number) methodObj).intValue();
                if (idx >= 0 && idx < authMethods.size()) {
                    AuthMethod authMethod = authMethods.get(idx);
                    if (authMethod.type().equals("oauth")) {
                        method = "code"; // oauth methods always use code flow in Java implementation
                    }
                }
            } else if (methodObj instanceof String) {
                method = (String) methodObj;
            }
        }

        try {
            OAuthAuthorization authorization = ProviderAuthManager.INSTANCE.buildAuthorizeUrl(providerID, method);
            if (authorization == null) {
                log.warn("No OAuth config found for provider " + providerID);
                return Result.error(400, "No OAuth configuration found for provider: " + providerID);
            }

            Map<String, Object> result = Map.of(
                    "url", (Object) authorization.url(),
                    "method", (Object) authorization.method(),
                    "instructions", (Object) authorization.instructions()
            );
            return Result.success(result);
        } catch (Exception e) {
            String message = e.getMessage() != null ? e.getMessage() : String.valueOf(e);
            log.warn("OAuth authorize error for provider " + providerID + ": " + message);
            return Result.error(400, message);
        }
    }

    /**
     * Handle OAuth callback — mirrors TS ProviderRoute.registerOAuthCallbackRoute.
     *
     * POST /{providerID}/oauth/callback (operationId: provider.oauth.callback)
     *
     * Request body: { "method": number, "code": string }
     *
     * Flow:
     * 1. Retrieve pending OAuth state for the provider
     * 2. Validate state parameter (CSRF check)
     * 3. Exchange authorization code for tokens via token endpoint
     * 4. Store tokens (access, refresh, expires) in ProviderAuthManager
     * 5. Return success or error
     */
    @PostMapping("/{providerID}/oauth/callback")
    public Result<Map<String, Object>> oauthCallback(
            @PathVariable String providerID,
            @RequestBody Map<String, Object> body) {

        String code = body.get("code") instanceof String ? (String) body.get("code") : null;
        String state = body.get("state") instanceof String ? (String) body.get("state") : null;

        try {
            OAuthCallbackResult callbackResult = ProviderAuthManager.INSTANCE.handleCallback(providerID, code, state);

            if (callbackResult.success()) {
                Map<String, Object> result = Map.of("authenticated", (Object) true);
                return Result.success(result);
            } else {
                log.warn("OAuth callback failed for provider " + providerID + ": " + callbackResult.error());
                return Result.error(400, callbackResult.error());
            }
        } catch (Exception e) {
            String message = e.getMessage() != null ? e.getMessage() : String.valueOf(e);
            log.warn("OAuth callback error for provider " + providerID + ": " + message);
            return Result.error(400, message);
        }
    }
}