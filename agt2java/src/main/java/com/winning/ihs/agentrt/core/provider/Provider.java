package com.winning.ihs.agentrt.core.provider;

import java.util.List;
import java.util.Map;

/**
 * Provider 基础定义 — 对应 TS 端 provider/core/Provider.ts。
 *
 * TS Provider 定义 Provider 接口：
 * - id、name、models、options、authType
 * - createLanguageModel(), createClient()
 *
 * Java adaptation: Spring AI ChatModel replaces TS provider abstraction.
 * This class is a structural 1:1 alignment with provider metadata.
 */
public class Provider {

    private String id;
    private String name;
    private String authType; // "apikey" or "oauth"
    private List<ProviderModel> models = List.of();
    private Map<String, String> options = Map.of();
    private boolean enabled = true;

    public Provider() {}

    public Provider(String id, String name, String authType, List<ProviderModel> models, Map<String, String> options, boolean enabled) {
        this.id = id;
        this.name = name;
        this.authType = authType;
        this.models = models;
        this.options = options;
        this.enabled = enabled;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getAuthType() { return authType; }
    public void setAuthType(String authType) { this.authType = authType; }
    public List<ProviderModel> getModels() { return models; }
    public void setModels(List<ProviderModel> models) { this.models = models; }
    public Map<String, String> getOptions() { return options; }
    public void setOptions(Map<String, String> options) { this.options = options; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public boolean requiresApiKey() {
        return "apikey".equals(authType);
    }

    public boolean requiresOAuth() {
        return "oauth".equals(authType);
    }
}