package com.winning.ihs.agentrt.core.memory.search;

/**
 * Hybrid Search 搜索选项 DTO。
 */
public class HybridSearchOptions {
    private double vectorWeight = 0.7;
    private double textWeight = 0.3;
    private int candidateMultiplier = 3;
    private boolean rerankEnabled = false;
    /** 当前工作空间 scope（agent:… / avatar:…）；空则仅 global */
    private String workspaceScope;
    /** Preload 是否合并 global 层记忆 */
    private boolean includeGlobal = true;

    public HybridSearchOptions() {}

    public double getVectorWeight() { return vectorWeight; }
    public void setVectorWeight(double vectorWeight) { this.vectorWeight = vectorWeight; }
    public double getTextWeight() { return textWeight; }
    public void setTextWeight(double textWeight) { this.textWeight = textWeight; }
    public int getCandidateMultiplier() { return candidateMultiplier; }
    public void setCandidateMultiplier(int candidateMultiplier) { this.candidateMultiplier = candidateMultiplier; }
    public boolean isRerankEnabled() { return rerankEnabled; }
    public void setRerankEnabled(boolean rerankEnabled) { this.rerankEnabled = rerankEnabled; }
    public String getWorkspaceScope() { return workspaceScope; }
    public void setWorkspaceScope(String workspaceScope) { this.workspaceScope = workspaceScope; }
    public boolean isIncludeGlobal() { return includeGlobal; }
    public void setIncludeGlobal(boolean includeGlobal) { this.includeGlobal = includeGlobal; }
}