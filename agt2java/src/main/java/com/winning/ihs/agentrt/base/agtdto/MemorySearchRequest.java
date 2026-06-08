package com.winning.ihs.agentrt.base.agtdto;

/**
    * 记忆搜索请求 — 包含查询关键词、最大结果数、最低相似度分数和路径前缀
 */
public class MemorySearchRequest {
    private String query; // 搜索关键词
    private String directory; // 记忆目录（与 memory_get 等一致）
    private String userId; // 用户ID（可选，默认从请求上下文获取）
    private int maxResults = 10; // 最大返回结果数
    private double minScore = 0.5; // 最低相似度分数阈值
    private String pathPrefix; // 路径前缀过滤

    public MemorySearchRequest() { }

    public String getQuery() { return query; }
    public void setQuery(String query) { this.query = query; }
    public String getDirectory() { return directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public int getMaxResults() { return maxResults; }
    public void setMaxResults(int maxResults) { this.maxResults = maxResults; }
    public double getMinScore() { return minScore; }
    public void setMinScore(double minScore) { this.minScore = minScore; }
    public String getPathPrefix() { return pathPrefix; }
    public void setPathPrefix(String pathPrefix) { this.pathPrefix = pathPrefix; }
}