package com.winning.ihs.agentrt.core.provider;

/**
 * Model API 信息 — 对应 TS 端 ProviderModel.api { id, url, npm }。
 */
public class ProviderApi {
    private String id = "";                                    // API 端点标识
    private String url = "";                                   // API 端点 URL
    private String npm = "@ai-sdk/openai-compatible";          // npm 包名

    public ProviderApi() {}

    public ProviderApi(String id, String url, String npm) {
        this.id = id;
        this.url = url;
        this.npm = npm;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getNpm() { return npm; }
    public void setNpm(String npm) { this.npm = npm; }
}