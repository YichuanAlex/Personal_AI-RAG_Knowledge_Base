package com.winning.ihs.agentrt.core.provider;

/**
 * Model 定义 — 对应 TS 端 ProviderModel。
 * 描述一个 AI 模型的完整信息，包含标识、能力、限制等。
 */
public class ProviderModel {
    private String id;           // Model 唯一标识
    private String providerID;   // 所属 Provider 标识
    private String name;         // Model 名称
    private String family;       // Model 系列
    private String key;
    private ProviderApi api = new ProviderApi();
    private boolean thinking = false;
    private boolean multimodal = false;
    private int maxOutputTokens = 0;
    private int contextWindow = 0;
    private ProviderLimit limit = new ProviderLimit();
    private ProviderCapabilities capabilities = new ProviderCapabilities();
    private String releaseDate = "";

    public ProviderModel() {}

    public ProviderModel(String id, String providerID, String name, String family, String key,
                         ProviderApi api, boolean thinking, boolean multimodal,
                         int maxOutputTokens, int contextWindow, ProviderLimit limit,
                         ProviderCapabilities capabilities, String releaseDate) {
        this.id = id;
        this.providerID = providerID;
        this.name = name;
        this.family = family;
        this.key = key;
        this.api = api;
        this.thinking = thinking;
        this.multimodal = multimodal;
        this.maxOutputTokens = maxOutputTokens;
        this.contextWindow = contextWindow;
        this.limit = limit;
        this.capabilities = capabilities;
        this.releaseDate = releaseDate;
    }

    public ProviderModel(String id, String name, String key, boolean thinking, boolean multimodal, int maxOutputTokens, int contextWindow) {
        this.id = id;
        this.name = name;
        this.key = key;
        this.thinking = thinking;
        this.multimodal = multimodal;
        this.maxOutputTokens = maxOutputTokens;
        this.contextWindow = contextWindow;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getProviderID() { return providerID; }
    public void setProviderID(String providerID) { this.providerID = providerID; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getFamily() { return family; }
    public void setFamily(String family) { this.family = family; }
    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }
    public ProviderApi getApi() { return api; }
    public void setApi(ProviderApi api) { this.api = api; }
    public boolean isThinking() { return thinking; }
    public void setThinking(boolean thinking) { this.thinking = thinking; }
    public boolean isMultimodal() { return multimodal; }
    public void setMultimodal(boolean multimodal) { this.multimodal = multimodal; }
    public int getMaxOutputTokens() { return maxOutputTokens; }
    public void setMaxOutputTokens(int maxOutputTokens) { this.maxOutputTokens = maxOutputTokens; }
    public int getContextWindow() { return contextWindow; }
    public void setContextWindow(int contextWindow) { this.contextWindow = contextWindow; }
    public ProviderLimit getLimit() { return limit; }
    public void setLimit(ProviderLimit limit) { this.limit = limit; }
    public ProviderCapabilities getCapabilities() { return capabilities; }
    public void setCapabilities(ProviderCapabilities capabilities) { this.capabilities = capabilities; }
    public String getReleaseDate() { return releaseDate; }
    public void setReleaseDate(String releaseDate) { this.releaseDate = releaseDate; }
}