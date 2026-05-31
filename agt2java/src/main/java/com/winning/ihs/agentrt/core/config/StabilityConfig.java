package com.winning.ihs.agentrt.core.config;

/** 稳定性与超时配置 — 镜像 TS ConfigInfoStability */
public class StabilityConfig {
    /** LLM API 请求超时（毫秒，默认 300000） */
    private int fetchTimeout = 300_000;
    /** LLM 流式 chunk 间隔超时（毫秒，默认 120000） */
    private int streamChunkTimeout = 120_000;
    /** 会话排队超时（毫秒，默认 300000） */
    private int queueTimeout = 300_000;
    /** 用户交互超时（毫秒，默认 300000） */
    private int interactionTimeout = 300_000;
    /** 数据库连接超时（毫秒，默认 30000） */
    private int dbConnectionTimeout = 30_000;
    /** 分享同步超时（毫秒，默认 30000） */
    private int shareSyncTimeout = 30_000;
    /** webfetch/websearch HTTP 连接超时（毫秒，默认 10000） */
    private int webFetchConnectTimeout = 10_000;
    /** webfetch/websearch HTTP 读取超时（毫秒，默认 30000） */
    private int webFetchReadTimeout = 30_000;

    public int getFetchTimeout() { return fetchTimeout; }
    public void setFetchTimeout(int fetchTimeout) { this.fetchTimeout = fetchTimeout; }
    public int getStreamChunkTimeout() { return streamChunkTimeout; }
    public void setStreamChunkTimeout(int streamChunkTimeout) { this.streamChunkTimeout = streamChunkTimeout; }
    public int getQueueTimeout() { return queueTimeout; }
    public void setQueueTimeout(int queueTimeout) { this.queueTimeout = queueTimeout; }
    public int getInteractionTimeout() { return interactionTimeout; }
    public void setInteractionTimeout(int interactionTimeout) { this.interactionTimeout = interactionTimeout; }
    public int getDbConnectionTimeout() { return dbConnectionTimeout; }
    public void setDbConnectionTimeout(int dbConnectionTimeout) { this.dbConnectionTimeout = dbConnectionTimeout; }
    public int getShareSyncTimeout() { return shareSyncTimeout; }
    public void setShareSyncTimeout(int shareSyncTimeout) { this.shareSyncTimeout = shareSyncTimeout; }
    public int getWebFetchConnectTimeout() { return webFetchConnectTimeout; }
    public void setWebFetchConnectTimeout(int webFetchConnectTimeout) { this.webFetchConnectTimeout = webFetchConnectTimeout; }
    public int getWebFetchReadTimeout() { return webFetchReadTimeout; }
    public void setWebFetchReadTimeout(int webFetchReadTimeout) { this.webFetchReadTimeout = webFetchReadTimeout; }
}