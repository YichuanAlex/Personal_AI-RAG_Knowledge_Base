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
    /** webfetch/websearch HTTP 连接超时（毫秒，默认 10000） */
    private int webFetchConnectTimeout = 10_000;
    /** webfetch/websearch HTTP 读取超时（毫秒，默认 30000） */
    private int webFetchReadTimeout = 30_000;
    /**
     * 流式 tool-call 是否在 SSE 层递增下发 arguments（供 write 等工具 pending UI）。
     * Spring AI 2.0 需 Spring Boot 4；当前在 1.1.x 通过 IncrementalToolArgsChatModel 实现。
     */
    private boolean incrementalToolArgs = true;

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
    public int getWebFetchConnectTimeout() { return webFetchConnectTimeout; }
    public void setWebFetchConnectTimeout(int webFetchConnectTimeout) { this.webFetchConnectTimeout = webFetchConnectTimeout; }
    public int getWebFetchReadTimeout() { return webFetchReadTimeout; }
    public void setWebFetchReadTimeout(int webFetchReadTimeout) { this.webFetchReadTimeout = webFetchReadTimeout; }
    public boolean isIncrementalToolArgs() { return incrementalToolArgs; }
    public void setIncrementalToolArgs(boolean incrementalToolArgs) { this.incrementalToolArgs = incrementalToolArgs; }
}